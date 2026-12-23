package com.coloros.mcs;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.PowerManager;
import android.os.SystemClock;
import java.io.File;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import org.json.JSONObject;

/** Read-only, sanitized projection of durable Framework state for the release console. */
final class ReleaseDashboardState {
    enum ClientFilter { ALL, REGISTERED, UNREGISTERED, PAUSED, MUTED }

    record Client(String app, String mini, String registrationId, String result,
            boolean accepted, boolean reregisterRequested, boolean paused,
            boolean notificationsOff, String notificationType,
            String pushTime, String signerStatus, boolean supported, boolean notified,
            boolean targetMissing) {
        String scopeId() { return app + "\u0000" + mini; }
        String displayName() {
            return mini.isEmpty() ? app : app + " / " + mini;
        }
        String maskedRegistrationId() {
            if (registrationId == null || registrationId.isEmpty()) return "未登记";
            if (registrationId.length() <= 4) return "••••";
            return "•••• " + registrationId.substring(registrationId.length() - 4);
        }
        String stateLabel() {
            if (targetMissing) return "目标不可用";
            if (reregisterRequested) return "等待重新注册";
            if (!accepted) return "未注册";
            if (!supported) return "接入异常";
            if (paused) return "已暂停";
            if (notificationsOff) return "通知关闭";
            return notified ? "活跃" : "已注册";
        }
        boolean active() {
            return supported && accepted && !reregisterRequested && !targetMissing
                    && notified && !paused && !notificationsOff;
        }
    }

    record PublishDiagnostic(String stage, String result, String previousMode, String exceptionClass,
            boolean delegateQuery, boolean targetChannelExists, boolean notifyStarted, long updatedAt) {}

    final boolean serviceEnabled;
    final String serviceStatus;
    final String sessionPhase;
    final boolean sessionWanted;
    final boolean connackAccepted;
    final boolean cloudSessionAccepted;
    final boolean sessionOnline;
    private final long connectedSinceMs;
    private static final DateTimeFormatter RECONNECT_TIME = DateTimeFormatter.ofPattern("HH:mm", java.util.Locale.ROOT);
    private static final DateTimeFormatter RECONNECT_DATE = DateTimeFormatter.ofPattern("MM-dd HH:mm", java.util.Locale.ROOT);
    private final long lastReconnectMs;
    final int pingResponses;
    final int consecutiveFailures;
    final long retryDelayMs;
    final boolean messageBlocked;
    final int messageBlockedCursor;
    final String messageBlockedReason;
    final int messageFailureCount;
    final int cursor;
    final int managedNotifications;
    final int recentNotifications;
    final int activeLiquidTasks;
    final boolean deviceEnrolled;
    final String setupStatus;
    final SetupFailure setupFailure;
    final String delegationSummary;
    final boolean delegationEnabled;
    final boolean delegationRevoking;
    final String delegationStatus;
    final List<RootNotificationDelegation.ClientDiagnostic> delegationDiagnostics;
    final String iconStatus;
    final long iconLastSuccess;
    final long iconLastAttempt;
    final boolean batteryExempt;
    final boolean notificationsEnabled;
    final boolean runtimeReady;
    final boolean rootAvailable;
    final ServiceRegion region;
    final List<Client> clients;
    final PublishDiagnostic diagnostic;

    private ReleaseDashboardState(Context context) {
        var service = context.getSharedPreferences(ReleaseServiceController.STATE, Context.MODE_PRIVATE);
        serviceEnabled = service.getBoolean("enabled", true);
        serviceStatus = service.getString("status", "WAITING");

        var session = context.getSharedPreferences(CnSessionService.STATE, Context.MODE_PRIVATE);
        sessionPhase = session.getString("phase", "STOPPED");
        sessionWanted = session.getBoolean("wanted", false);
        consecutiveFailures = session.getInt("consecutive_failures", 0);
        retryDelayMs = session.getLong("retry_delay_ms", 0);
        messageBlocked = session.getBoolean("message_blocked", false);
        messageBlockedCursor = session.getInt("message_blocked_cursor", -1);
        messageBlockedReason = session.getString("message_blocked_reason", "");
        messageFailureCount = session.getInt("message_failure_count", 0);
        String report = session.getString("attempt_report", "");
        var attempt = report.matches("cn_service_run_[1-9][0-9]*_attempt_[1-9][0-9]*")
                ? context.getSharedPreferences(report, Context.MODE_PRIVATE) : null;
        connackAccepted = attempt != null && attempt.getBoolean("initial_connack_accepted", false);
        pingResponses = attempt == null ? 0 : attempt.getInt("ping_responses", 0);
        cloudSessionAccepted = attempt != null
                && (attempt.getBoolean("cloud_session_accepted", false) || pingResponses > 0);
        sessionOnline = serviceEnabled && "CONNECTED".equals(sessionPhase) && connackAccepted;
        connectedSinceMs = sessionOnline
                ? attempt.getLong("connected_since_elapsed_ms", -1L) : -1L;
        lastReconnectMs = session.getLong(CnSessionService.LAST_RECONNECT_MS, 0L);

        var receipt = context.getSharedPreferences(CnNotificationReceipt.STATE, Context.MODE_PRIVATE);
        cursor = receipt.getInt("cursor", -1);
        managedNotifications = countJsonObjects(receipt.getString(NotificationLedger.KEY, "{}"));
        recentNotifications = NotificationLedger.recentDeliveryCount(
                context, System.currentTimeMillis());

        var liquid = context.getSharedPreferences(LiquidTasks.STATE, Context.MODE_PRIVATE);
        activeLiquidTasks = countActiveLiquidTasks(liquid.getString("tasks", "{}"));

        deviceEnrolled = DeviceEnrollment.accepted(context);
        var setup = context.getSharedPreferences(ReleaseSetup.STATE, Context.MODE_PRIVATE);
        setupStatus = setup.getString("status", "");
        setupFailure = new SetupFailure(setup.getString("failure_stage", ""),
                setup.getString("failure_class", ""), setup.getString("failure_reason", ""),
                setup.getInt("failure_http", 0), setup.getInt("failure_server_code", Integer.MIN_VALUE));

        var delegation = context.getSharedPreferences(RootNotificationDelegation.STATE, Context.MODE_PRIVATE);
        delegationEnabled = delegation.getBoolean("enabled", false);
        delegationRevoking = delegation.getBoolean("revoke_pending", false)
                || "REVOKE_FAILED".equals(delegation.getString("last_status", ""));
        delegationDiagnostics = RootNotificationDelegation.diagnostics(context);
        delegationStatus = delegationEnabled ? RootNotificationDelegation.aggregateStatus(delegationDiagnostics)
                : delegation.getString("last_status", "DISABLED");
        delegationSummary = RootNotificationDelegation.summary(context, delegationDiagnostics);

        var icons = context.getSharedPreferences(NotificationIconCatalog.STATE, Context.MODE_PRIVATE);
        iconStatus = NotificationIconCatalog.status(context);
        iconLastSuccess = icons.getLong("last_success", 0);
        iconLastAttempt = icons.getLong("last_attempt", 0);

        var power = context.getSystemService(PowerManager.class);
        batteryExempt = power == null || power.isIgnoringBatteryOptimizations(context.getPackageName());
        notificationsEnabled = context.getSystemService(android.app.NotificationManager.class)
                .areNotificationsEnabled();
        runtimeReady = ReleaseServiceController.hasRuntime(context);
        rootAvailable = hasRootBinary();
        region = ServiceRegion.current(context);
        clients = Collections.unmodifiableList(scanClients(context));
        diagnostic = readDiagnostic(context);
    }

    static ReleaseDashboardState read(Context context) {
        return new ReleaseDashboardState(context.getApplicationContext());
    }

    List<Client> filtered(ClientFilter filter) {
        List<Client> result = new ArrayList<>();
        for (Client client : clients) {
            boolean include = switch (filter) {
                case ALL -> true;
                case REGISTERED -> client.supported() && client.accepted()
                        && !client.paused() && !client.notificationsOff();
                case UNREGISTERED -> client.supported() && !client.accepted();
                case PAUSED -> client.paused();
                case MUTED -> client.notificationsOff();
            };
            if (include) result.add(client);
        }
        return result;
    }

    int integratedAppCount() {
        var packages = new java.util.HashSet<String>();
        for (Client client : clients) if (client.supported()) packages.add(client.app());
        return packages.size();
    }

    int registeredAppCount() {
        var packages = new java.util.HashSet<String>();
        for (Client client : clients) if (client.supported() && client.accepted()) packages.add(client.app());
        return packages.size();
    }

    int activeClients() {
        int count = 0;
        for (Client client : clients) if (client.active()) count++;
        return count;
    }

    int pausedClients() {
        int count = 0;
        for (Client client : clients) if (client.paused()) count++;
        return count;
    }

    int mutedClients() {
        int count = 0;
        for (Client client : clients) if (client.notificationsOff()) count++;
        return count;
    }

    String connectionHeadline() {
        if (!serviceEnabled) return "推送服务已停用";
        if (messageBlocked) return "消息无法处理，连接已暂停";
        if (sessionOnline) return "长连接在线";
        if ("CONNECTED".equals(sessionPhase)) return "正在确认连接状态";
        if ("CONNECTING".equals(sessionPhase) || "PREPARING".equals(sessionPhase)) return "正在建立连接";
        if ("BACKOFF".equals(sessionPhase)) return "连接中断，正在重试";
        if ("WAITING_NETWORK".equals(sessionPhase)) return "等待可用网络";
        if ("WAITING_DEVICE_IDLE".equals(sessionPhase)) return "设备休眠，连接暂缓";
        if (sessionWanted) return "服务已请求启动";
        return "推送服务未连接";
    }

    String connectionDuration() {
        long now = SystemClock.elapsedRealtime();
        if (connectedSinceMs < 0 || connectedSinceMs > now) return "—";
        return formatDuration(now - connectedSinceMs);
    }

    static String formatDuration(long elapsedMs) {
        long minutes = elapsedMs / 60_000L;
        if (minutes == 0) return "不足 1 分钟";
        if (minutes < 60) return minutes + " 分钟";
        long hours = minutes / 60;
        if (hours < 24) return hours + " 小时 " + minutes % 60 + " 分";
        return hours / 24 + " 天 " + hours % 24 + " 小时";
    }

    static String reconnectTime(long millis, long now) {
        if (millis <= 0 || millis > now) return "—";
        var zone = ZoneId.systemDefault();
        var time = Instant.ofEpochMilli(millis).atZone(zone);
        var today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate();
        return time.format(time.toLocalDate().equals(today) ? RECONNECT_TIME : RECONNECT_DATE);
    }

    String sessionDescription() {
        if (messageBlocked) {
            return "自动重试已暂停。重置消息队列会跳过当前消息并恢复连接；可能丢失该条消息。";
        }
        if (sessionOnline) return "最近重连 " + reconnectTime(lastReconnectMs, System.currentTimeMillis());
        if ("BACKOFF".equals(sessionPhase) && retryDelayMs > 0) {
            return "第 " + consecutiveFailures + " 次连续失败，计划 "
                    + Math.max(1, Math.round(retryDelayMs / 1000f)) + " 秒后重试。";
        }
        if (!deviceEnrolled) return "设备尚未完成 " + region.code + " 区域登记。";
        if (!runtimeReady) return "需要完成配置";
        return "";
    }

    private static List<Client> scanClients(Context context) {
        List<Client> result = new ArrayList<>();
        var supported = SupportedPushApps.query(context);
        var notified = NotificationLedger.notifiedScopes(context);
        var recorded = new java.util.HashSet<String>();
        File directory = new File(context.getApplicationInfo().dataDir, "shared_prefs");
        File[] files = directory.listFiles((dir, name) ->
                name.startsWith("client_registration_") && name.endsWith(".xml"));
        for (File file : files == null ? new File[0] : files) {
            String name = file.getName().substring(0, file.getName().length() - 4);
            try {
                SharedPreferences state = context.getSharedPreferences(name, Context.MODE_PRIVATE);
                String app = state.getString("client_package", "");
                String mini = state.getString("mini_program", "");
                if (app.isEmpty()) continue;
                String expected = ClientRegistrationStore.key(app, mini);
                if (!expected.equals(name)) continue;
                String resultValue = state.getString("result", "");
                String registrationId = state.getString("registration_id", "");
                boolean accepted = "APP_REGISTRATION_ACCEPTED".equals(resultValue)
                        && AppRegistrationResponse.validId(registrationId)
                        && !state.getBoolean("unregistered", false)
                        && !state.getBoolean("cloud_unregistration_confirmed", false);
                String signer = state.getString("signer", "");
                String signerStatus = signer.isEmpty() ? "未固定"
                        : signer.contains(",") ? "多重签名已固定" : "签名已固定";
                boolean supportedClient = supported.contains(app)
                        || SupportedPushApps.installed(context, app);
                if (!supportedClient) continue;
                result.add(new Client(app, mini, registrationId, resultValue, accepted,
                        state.getBoolean("reregister_requested", false),
                        state.getBoolean("paused", false),
                        state.getInt("notification_switch", 0) == 2,
                        Integer.toString(state.getInt("notification_type", 0)),
                        state.getString("push_time", ""), signerStatus, supportedClient,
                        notified.contains(app + "\u0000" + mini),
                        state.getBoolean("target_missing", false)));
                recorded.add(app);
            } catch (Exception ignored) {
                // A corrupt partition stays hidden rather than being guessed or repaired from the UI.
            }
        }
        for (String app : supported) {
            if (!recorded.contains(app)) result.add(new Client(app, "", "", "SDK_DISCOVERED",
                    false, false, false, false, "0", "", "未固定", true,
                    notified.contains(app + "\u0000"), false));
        }
        result.sort(Comparator.comparing((Client client) -> !client.accepted())
                .thenComparing(Client::app).thenComparing(Client::mini));
        return result;
    }

    private static int countJsonObjects(String json) {
        try { return new JSONObject(json).length(); } catch (Exception invalid) { return 0; }
    }

    private static int countActiveLiquidTasks(String json) {
        int count = 0;
        try {
            JSONObject tasks = new JSONObject(json);
            var keys = tasks.keys();
            while (keys.hasNext()) {
                JSONObject task = tasks.optJSONObject(keys.next());
                if (task != null && task.optBoolean("active") && !task.optBoolean("dismissed")) count++;
            }
        } catch (Exception ignored) { }
        return count;
    }

    private static PublishDiagnostic readDiagnostic(Context context) {
        var state = context.getSharedPreferences(NotificationPublisher.DIAGNOSTIC_STATE, Context.MODE_PRIVATE);
        return new PublishDiagnostic(
                state.getString("stage", "NONE"),
                state.getString("notify_result", "none"),
                state.getString("previous_mode", "none"),
                state.getString("exception_class", "none"),
                state.getBoolean("delegate_query", false),
                state.getBoolean("target_channel_exists", false),
                state.getBoolean("notify_started", false),
                state.getLong("updated_at", 0));
    }

    private static boolean hasRootBinary() {
        return ZygiskTargetManager.rootBinaryPresent();
    }
}
