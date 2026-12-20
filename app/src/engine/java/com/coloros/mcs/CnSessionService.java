package com.coloros.mcs;

import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.IBinder;
import android.os.Build;
import android.os.PowerManager;
import android.os.SystemClock;

/** User-started CN session using existing own-UID enrollment; never enrolls or replays SDK callbacks. */
public final class CnSessionService extends Service {
    static final String STATE = "cn_session_service";
    static final String LAST_RECONNECT_MS = "last_reconnect_ms";
    private static final String LAST_CONNECTED_ATTEMPT = "last_connected_attempt";

    static String previousConnection(Context context) {
        var state = context.getSharedPreferences(STATE, MODE_PRIVATE);
        if (state.contains(LAST_CONNECTED_ATTEMPT)) return state.getString(LAST_CONNECTED_ATTEMPT, "");
        String attempt = state.getString("attempt_report", "");
        if (!attempt.matches("cn_service_run_[1-9][0-9]*_attempt_[1-9][0-9]*")) return "";
        return context.getSharedPreferences(attempt, MODE_PRIVATE)
                .getBoolean("initial_connack_accepted", false) ? attempt : "";
    }

    static void recordConnection(Context context, String attempt, boolean accepted, long timeMs) {
        var state = context.getSharedPreferences(STATE, MODE_PRIVATE);
        if (!attempt.equals(state.getString("attempt_report", ""))) return;
        var update = state.edit().putString("phase", accepted ? "CONNECTED" : "REJECTED");
        if (accepted) {
            String previous = state.getString(LAST_CONNECTED_ATTEMPT, "");
            if (!previous.isEmpty() && !attempt.equals(previous)) update.putLong(LAST_RECONNECT_MS, timeMs);
            update.putString(LAST_CONNECTED_ATTEMPT, attempt);
        }
        update.commit();
        if (accepted && context instanceof CnSessionService service) {
            CompatibilityService.setConnected(service, true);
        }
    }
    static final String START = "com.coloros.mcs.CN_SESSION_START";
    static final String RESUME = "com.coloros.mcs.CN_SESSION_RESUME";
    static final String STOP = "com.coloros.mcs.CN_SESSION_STOP";
    private static final int MESSAGE_RETRY_LIMIT = 3;
    private static final long MESSAGE_RETRY_WINDOW_MS = 10 * 60 * 1000L;
    private static final long MESSAGE_RETRY_DELAY_MS = 2500L;
    private static final long MESSAGE_ISOLATE_DELAY_MS = 1000L;
    private static volatile CnSessionService active;
    static void requestPing(Context c) {
        if (!c.getSharedPreferences("release_service", 0).getBoolean("enabled", true)) return;
        CnSessionService service = active;
        if (service != null && service.connection != null) service.connection.requestPing();
        else ProviderPlatform.start(c);
    }
    private final Object wake = new Object();
    private volatile boolean stopping;
    private volatile String stopReason = "none";
    private volatile CnSessionConnection.Control connection;
    private Thread worker;
    private ConnectivityManager connectivity;
    private PowerManager power;
    private Network network;
    private boolean callbackRegistered;
    private boolean idleReceiverRegistered;

    private final BroadcastReceiver idleReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (intent != null && PowerManager.ACTION_DEVICE_IDLE_MODE_CHANGED.equals(intent.getAction()))
                networkChanged();
        }
    };

    private final ConnectivityManager.NetworkCallback networkCallback =
            new ConnectivityManager.NetworkCallback() {
                @Override public void onAvailable(Network value) { networkChanged(); }
                @Override public void onLost(Network value) { networkChanged(); }
                @Override public void onCapabilitiesChanged(Network value, NetworkCapabilities caps) {
                    networkChanged();
                }
            };

    @Override public void onCreate() {
        super.onCreate();
        active = this;
        CompatibilityService.startSession(this);
        connectivity = getSystemService(ConnectivityManager.class);
        power = getSystemService(PowerManager.class);
        network = connectivity.getActiveNetwork();
    }

    // Sync persistence is intentional: state must survive a process exit before proceeding.
    @android.annotation.SuppressLint("ApplySharedPref")
    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        SharedPreferences state = getSharedPreferences(STATE, MODE_PRIVATE);
        String action = intent == null ? null : intent.getAction();
        if (STOP.equals(action)) {
            state.edit().putBoolean("wanted", false).commit();
            stopConnection("USER_STOP");
            stopSelf();
            return START_NOT_STICKY;
        }
        if (!START.equals(action) && !((intent == null || RESUME.equals(action))
                && state.getBoolean("wanted", false))) {
            if (worker == null) stopSelf();
            return START_NOT_STICKY;
        }
        if (worker != null && worker.isAlive()) return START_STICKY;
        if (!ready()) {
            state.edit().putBoolean("wanted", false).putString("phase", "PRECONDITIONS_FAILED").commit();
            stopSelf();
            return START_NOT_STICKY;
        }
        int sequence = state.getInt("run_sequence", 0);
        if (sequence < 0 || sequence == Integer.MAX_VALUE) {
            state.edit().putBoolean("wanted", false).putString("phase", "RUN_COUNTER_INVALID").commit();
            stopSelf();
            return START_NOT_STICKY;
        }
        String run = "cn_service_run_" + (sequence + 1);
        retainInterruptedRun();
        // Reserve the sequence before creating the run, so process death cannot reuse an existing guard.
        if (getSharedPreferences(run, MODE_PRIVATE).contains("result")
                || !state.edit().putInt("run_sequence", sequence + 1).putString("run_report", run)
                        .putString("phase", "STARTING").putBoolean("wanted", true).putInt("attempts", 0)
                        .putString(LAST_CONNECTED_ATTEMPT, previousConnection(this))
                        .remove("attempt_report").commit()
                || !getSharedPreferences(run, MODE_PRIVATE).edit()
                        .putString("result", "RUNNING").putLong("started_elapsed_ms", SystemClock.elapsedRealtime()).commit()) {
            state.edit().putBoolean("wanted", false).putString("phase", "RUN_GUARD_FAILED").commit();
            stopSelf();
            return START_NOT_STICKY;
        }
        stopping = false;
        ServiceEventLog.record(this, "SESSION_STARTING");
        stopReason = "none";
        getSharedPreferences(run, MODE_PRIVATE).edit().putString("start_reason",
                intent == null ? "STICKY_RESTART" : RESUME.equals(action) ? "SAVED_START" : "USER_START").commit();
        try {
            if (!callbackRegistered) {
                connectivity.registerDefaultNetworkCallback(networkCallback);
                callbackRegistered = true;
            }
            if (!idleReceiverRegistered) {
                var filter = new IntentFilter(PowerManager.ACTION_DEVICE_IDLE_MODE_CHANGED);
                if (Build.VERSION.SDK_INT >= 33) registerReceiver(idleReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
                else registerReceiver(idleReceiver, filter);
                idleReceiverRegistered = true;
            }
        } catch (RuntimeException e) {
            state.edit().putBoolean("wanted", false).putString("phase", "NETWORK_CALLBACK_FAILED").commit();
            getSharedPreferences(run, MODE_PRIVATE).edit().putString("result", "NETWORK_CALLBACK_FAILED").commit();
            stopSelf();
            return START_NOT_STICKY;
        }
        worker = new Thread(() -> maintain(run), "cn-persistent-session");
        worker.start();
        return START_STICKY;
    }

    private boolean ready() {
        return ready(this);
    }

    static boolean ready(Context context) {
        var contract = context.getSharedPreferences("connect_contract_preflight", MODE_PRIVATE);
        var registration = context.getSharedPreferences("app_registration_state", MODE_PRIVATE);
        if (!DeviceEnrollment.accepted(context)) return false;
        if ("release".equals(BuildConfig.BUILD_TYPE)) return true;
        if (contract.getInt("downlink_codec_cases", 0) != 441 || contract.getInt("push_envelope_cases", 0) != 45) return false;
        if (!SdkRegistrationResearch.CLIENT.equals(registration.getString("client_package", ""))
                || !AppRegistrationResponse.validId(registration.getString("registration_id", ""))) return false;
        try { SdkRegistrationResearch.verifiedClient(context); return true; }
        catch (Exception e) { return false; }
    }

    // Sync persistence is intentional: state must survive a process exit before proceeding.
    @android.annotation.SuppressLint("ApplySharedPref")
    private void maintain(String run) {
        int attempts = 0, failures = 0, recovered = 0;
        String result = "STOPPED";
        try {
            while (!stopping) {
                while (!stopping && (!online() || idlePaused())) {
                    phase(idlePaused() ? "WAITING_DEVICE_IDLE" : "WAITING_NETWORK");
                    synchronized (wake) {
                        if (!stopping && (!online() || idlePaused())) wake.wait(30000);
                    }
                }
                if (stopping) break;
                phase("PREPARING");
                var control = new CnSessionConnection.Control();
                connection = control;
                if (idlePaused()) control.cancel("DEVICE_IDLE");
                var material = SessionPreparation.prepare(this);
                if (!"SESSION_INPUTS_READY".equals(material.result) || material.frame == null) {
                    material.close();
                    result = "INPUTS_FAILED";
                    break;
                }
                String attempt = run + "_attempt_" + (++attempts);
                var guard = getSharedPreferences(attempt, MODE_PRIVATE);
                if (guard.contains("result") || !guard.edit().putString("result", "RUNNING").commit()) {
                    material.close();
                    result = "ATTEMPT_GUARD_FAILED";
                    break;
                }
                getSharedPreferences(STATE, MODE_PRIVATE).edit().putString("attempt_report", attempt)
                        .putInt("attempts", attempts).putString("phase", "CONNECTING").commit();
                CnSessionConnection.Outcome outcome;
                try (material) {
                    outcome = CnSessionConnection.run(this, material, attempt, control, true);
                }
                connection = null;
                if (stopping) break;
                boolean changed = "NETWORK_CHANGED".equals(outcome.cancelReason())
                        || "DEVICE_IDLE".equals(outcome.cancelReason());
                if (!changed && outcome.messageFailure() != null) {
                    var failure = outcome.messageFailure();
                    int count = recordMessageFailure(failure);
                    if (count >= MESSAGE_RETRY_LIMIT) {
                        if (count == MESSAGE_RETRY_LIMIT && failure.sequence() > failure.cursor()
                                && CnNotificationReceipt.requestSkip(this, failure.sequence(),
                                    failure.fingerprint(), failure.reason())) {
                            phase("MESSAGE_ISOLATED");
                            CompatibilityService.setConnected(this, false);
                            waitFor(MESSAGE_ISOLATE_DELAY_MS);
                            continue;
                        }
                        markMessageBlocked(failure);
                        result = "MESSAGE_BLOCKED";
                        break;
                    }
                    phase("MESSAGE_RETRY");
                    CompatibilityService.setConnected(this, false);
                    getSharedPreferences(STATE, MODE_PRIVATE).edit()
                            .putLong("retry_delay_ms", MESSAGE_RETRY_DELAY_MS)
                            .putInt("consecutive_failures", 0).commit();
                    ServiceEventLog.record(this, "SESSION_BACKOFF");
                    waitFor(MESSAGE_RETRY_DELAY_MS);
                    continue;
                }
                if (!changed && !outcome.retryable()) {
                    result = "CONNECTION_FAILED";
                    break;
                }
                if (outcome.pingResponses() > 0) {
                    failures = 0;
                    recovered++;
                    clearMessageFailure(this);
                }
                long delay = changed || !online() || idlePaused() ? 2500 : retryDelay(++failures);
                if (delay < 0) { result = "RETRY_LIMIT"; break; }
                CompatibilityService.setConnected(this, false);
                getSharedPreferences(STATE, MODE_PRIVATE).edit().putLong("retry_delay_ms", delay)
                        .putInt("consecutive_failures", failures).putString("phase", "BACKOFF").commit();
                ServiceEventLog.record(this, "SESSION_BACKOFF");
                waitFor(delay);
            }
        } catch (InterruptedException e) {
            result = stopping ? "STOPPED" : "INTERRUPTED";
            Thread.currentThread().interrupt();
        } catch (RuntimeException | LinkageError e) {
            // No exception text, private metadata or original-runtime diagnostic is exported.
            result = "LOCAL_FAILURE";
            ServiceEventLog.recordDiagnostic(this, "SESSION_LOCAL_FAILURE", "",
                    getSharedPreferences(STATE, MODE_PRIVATE).getString("phase", "UNKNOWN"),
                    "LOCAL_FAILURE", ServiceEventLog.exceptionType(e));
        } finally {
            connection = null;
            finishRun(run, result, attempts, recovered);
        }
    }

    // Sync persistence is intentional: state must survive a process exit before proceeding.
    @android.annotation.SuppressLint("ApplySharedPref")
    void retainInterruptedRun() {
        var state = getSharedPreferences(STATE, MODE_PRIVATE);
        String run = state.getString("run_report", "");
        if (!run.matches("cn_service_run_[1-9][0-9]*")) return;
        var report = getSharedPreferences(run, MODE_PRIVATE);
        if (!"RUNNING".equals(report.getString("result", ""))) return;
        report.edit().putString("result", "PROCESS_INTERRUPTED")
                .putBoolean("recovered_after_process_death", true).commit();
        String attempt = state.getString("attempt_report", "");
        if (!attempt.matches(java.util.regex.Pattern.quote(run) + "_attempt_[1-9][0-9]*")) return;
        var partial = getSharedPreferences(attempt, MODE_PRIVATE);
        if ("RUNNING".equals(partial.getString("result", "")))
            partial.edit().putString("result", "PROCESS_INTERRUPTED")
                    .putBoolean("recovered_after_process_death", true).commit();
    }

    // Sync persistence is intentional: state must survive a process exit before proceeding.
    @android.annotation.SuppressLint("ApplySharedPref")
    void finishRun(String run, String result, int attempts, int recovered) {
        ServiceEventLog.record(this, "SESSION_" + result);
        android.util.Log.i("McsCnSession", "Session ended: " + result);
        getSharedPreferences(run, MODE_PRIVATE).edit()
                .putString("result", "SERVICE_DESTROYED".equals(stopReason) ? "SERVICE_DESTROYED" : result)
                .putInt("attempts", attempts).putInt("healthy_sessions_before_reconnect", recovered)
                .putBoolean("cloud_registration_repeated", false).putBoolean("sdk_callback_sent", false)
                .putBoolean("test_message_sent", false).commit();
        var state = getSharedPreferences(STATE, MODE_PRIVATE);
        // A dying worker must not clear the desired state of a newer service run.
        if (!run.equals(state.getString("run_report", ""))) return;
        boolean resume = "SERVICE_DESTROYED".equals(stopReason) && state.getBoolean("wanted", false);
        state.edit().putString("phase", resume ? "AWAITING_RESTART" : result).putBoolean("wanted", resume).commit();
        if (!resume) stopSelf();
    }

    /** Stop retrying six consecutive transport failures; authentication/protocol errors never reach this policy. */
    static long retryDelay(int failures) {
        if (failures < 1) throw new IllegalArgumentException();
        return failures >= 6 ? -1 : Math.min(60000L, 5000L << (failures - 1));
    }

    private void waitFor(long delay) throws InterruptedException {
        long until = SystemClock.elapsedRealtime() + delay;
        synchronized (wake) {
            while (!stopping && SystemClock.elapsedRealtime() < until)
                wake.wait(Math.max(1, until - SystemClock.elapsedRealtime()));
        }
    }

    @android.annotation.SuppressLint("ApplySharedPref")
    private int recordMessageFailure(CnSessionConnection.MessageFailure failure) {
        var state = getSharedPreferences(STATE, MODE_PRIVATE);
        long now = System.currentTimeMillis();
        long last = state.getLong("message_failure_at", 0);
        boolean same = failure.sequence() == state.getInt("message_failure_sequence", -1)
                && failure.cursor() == state.getInt("message_failure_cursor", -1)
                && failure.reason().equals(state.getString("message_failure_reason", ""))
                && failure.fingerprint().equals(state.getString("message_failure_fingerprint", ""));
        int count = same && last > 0 && now - last <= MESSAGE_RETRY_WINDOW_MS
                ? state.getInt("message_failure_count", 0) + 1 : 1;
        state.edit()
                .putInt("message_failure_sequence", failure.sequence())
                .putInt("message_failure_cursor", failure.cursor())
                .putString("message_failure_reason", failure.reason())
                .putString("message_failure_fingerprint", failure.fingerprint())
                .putInt("message_failure_count", count)
                .putLong("message_failure_at", now)
                .putInt("message_failure_channel", failure.channel())
                .putInt("message_failure_type", failure.type())
                .putInt("message_failure_bytes", failure.bytes())
                .putBoolean("message_failure_aligned", failure.aligned())
                .putBoolean("message_blocked", false)
                .commit();
        ServiceEventLog.recordMessageRetry(this, failure.sequence(), failure.cursor(),
                failure.reason(), count, MESSAGE_RETRY_LIMIT);
        return count;
    }

    @android.annotation.SuppressLint("ApplySharedPref")
    private void markMessageBlocked(CnSessionConnection.MessageFailure failure) {
        getSharedPreferences(STATE, MODE_PRIVATE).edit()
                .putBoolean("message_blocked", true)
                .putString("message_blocked_reason", failure.reason())
                .putInt("message_blocked_cursor", failure.cursor())
                .putInt("message_blocked_channel", failure.channel())
                .putInt("message_blocked_type", failure.type())
                .putInt("message_blocked_bytes", failure.bytes())
                .putBoolean("message_blocked_aligned", failure.aligned())
                .putLong("message_blocked_at", System.currentTimeMillis())
                .putString("phase", "MESSAGE_BLOCKED").commit();
        ServiceEventLog.recordQueueBlocked(this, failure.cursor(), failure.reason(),
                failure.channel(), failure.type(), failure.bytes(), failure.aligned());
    }

    @android.annotation.SuppressLint("ApplySharedPref")
    static void clearMessageFailure(Context context) {
        context.getSharedPreferences(STATE, MODE_PRIVATE).edit()
                .remove("message_failure_sequence")
                .remove("message_failure_cursor")
                .remove("message_failure_reason")
                .remove("message_failure_fingerprint")
                .remove("message_failure_count")
                .remove("message_failure_at")
                .remove("message_failure_channel")
                .remove("message_failure_type")
                .remove("message_failure_bytes")
                .remove("message_failure_aligned")
                .remove("message_blocked")
                .remove("message_blocked_reason")
                .remove("message_blocked_cursor")
                .remove("message_blocked_channel")
                .remove("message_blocked_type")
                .remove("message_blocked_bytes")
                .remove("message_blocked_aligned")
                .remove("message_blocked_at")
                .commit();
    }

    private boolean online() {
        Network active = connectivity.getActiveNetwork();
        NetworkCapabilities caps = connectivity.getNetworkCapabilities(active);
        return caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
    }

    boolean idlePaused() {
        return power.isDeviceIdleMode() && !power.isIgnoringBatteryOptimizations(getPackageName());
    }

    private void networkChanged() {
        Network active = connectivity.getActiveNetwork();
        if (!java.util.Objects.equals(network, active)) {
            network = active;
            var current = connection;
            if (current != null) current.cancel("NETWORK_CHANGED");
        }
        if (idlePaused()) {
            var current = connection;
            if (current != null) current.cancel("DEVICE_IDLE");
        }
        synchronized (wake) { wake.notifyAll(); }
    }

    // Sync persistence is intentional: state must survive a process exit before proceeding.
    @android.annotation.SuppressLint("ApplySharedPref")
    private void phase(String value) {
        ServiceEventLog.record(this, "SESSION_" + value);
        getSharedPreferences(STATE, MODE_PRIVATE).edit().putString("phase", value).commit();
    }

    private void stopConnection(String reason) {
        if ("none".equals(stopReason) || "USER_STOP".equals(reason)) stopReason = reason;
        stopping = true;
        var current = connection;
        if (current != null) current.cancel(reason);
        synchronized (wake) { wake.notifyAll(); }
        if (worker != null) worker.interrupt();
    }

    @Override public void onDestroy() {
        if (active == this) active = null;
        stopConnection("SERVICE_DESTROYED");
        if (callbackRegistered) connectivity.unregisterNetworkCallback(networkCallback);
        if (idleReceiverRegistered) unregisterReceiver(idleReceiver);
        super.onDestroy();
        CompatibilityService.endSession(this);
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override protected void dump(java.io.FileDescriptor fd, java.io.PrintWriter writer, String[] args) {
        var state = getSharedPreferences(STATE, MODE_PRIVATE);
        writer.println("phase=" + state.getString("phase", "STOPPED"));
        writer.println("wanted=" + state.getBoolean("wanted", false));
        var setup = getSharedPreferences("release_setup", MODE_PRIVATE);
        writer.println("setup_status=" + setup.getString("status", "MIGRATED"));
        writer.println("device_enrollment_accepted=" + DeviceEnrollment.accepted(this));
        writer.println("enrollment_attempts=" + setup.getInt("enrollment_attempt", 0));
        String enrollment = setup.getString("enrollment_report", "");
        if (enrollment.matches("release_enrollment_attempt_[0-9]+")) {
            var result = getSharedPreferences(enrollment, MODE_PRIVATE);
            writer.println("enrollment_result=" + result.getString("result", "UNKNOWN"));
            writer.println("enrollment_http_status=" + result.getInt("http_status", 0));
        }
        String report = state.getString("attempt_report", "");
        if (report.matches("cn_service_run_[0-9]+_attempt_[0-9]+")) {
            var attempt = getSharedPreferences(report, MODE_PRIVATE);
            writer.println("connack_accepted=" + attempt.getBoolean("initial_connack_accepted", false));
            writer.println("ping_responses=" + attempt.getInt("ping_responses", 0));
        }
    }
}
