package com.coloros.mcs;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.os.Bundle;
import android.os.IBinder;
import android.os.Parcel;
import android.os.Process;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.Proxy;
import java.net.URL;
import java.util.Map;
import org.json.JSONObject;

/** Non-exported manual experiment; no SDK credentials in Intents, saved state or reports. */
public final class AppRegistrationResearchActivity extends Activity {
    private static ClassLoader loadedRuntime;
    private TextView status;
    private Button send;
    private Bundle request;
    private Map<String, String> fields;
    private ClassLoader runtime;
    private boolean bound, destroyed;
    private final ServiceConnection bridge = new ServiceConnection() {
        @Override public void onServiceConnected(ComponentName name, IBinder binder) {
            Parcel data = Parcel.obtain(), reply = Parcel.obtain();
            try {
                data.writeInterfaceToken(RegistrationRequestBridge.DESCRIPTOR);
                if (!binder.transact(1, data, reply, 0)) throw new IllegalStateException();
                reply.readException();
                request = SdkRegistrationResearch.checkedRequest(reply.readBundle(getClassLoader()));
                new Thread(() -> prepare(), "app-registration-preflight").start();
            } catch (Exception e) {
                status.setText("No fresh pinned-client request. Cold-start NotifyMe, then reopen this screen.");
            } finally {
                data.recycle(); reply.recycle();
                if (bound) { unbindService(this); bound = false; }
            }
        }
        @Override public void onServiceDisconnected(ComponentName name) { }
    };

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        status = new TextView(this);
        status.setText("NotifyMe 6.1 only. Target signature is pinned; started-service sender is unverified.\nOffline preflight.");
        layout.addView(status);
        send = new Button(this);
        send.setText("Submit ONE real CN app registration");
        send.setEnabled(false);
        send.setFilterTouchesWhenObscured(true);
        send.setOnClickListener(v -> {
            send.setEnabled(false);
            SharedPreferences report = getSharedPreferences("app_registration_cloud", MODE_PRIVATE);
            if (report.contains("result")) { status.setText("Existing cloud report retained. No new request."); return; }
            if (!report.edit().putString("result", "RUNNING").commit()) {
                status.setText("Cannot persist attempt guard. No request."); return;
            }
            new Thread(() -> submit(), "app-registration-once").start();
        });
        layout.addView(send);
        setContentView(layout);
        SharedPreferences cloud = getSharedPreferences("app_registration_cloud", MODE_PRIVATE);
        if (cloud.contains("result")) {
            if ("APP_REGISTRATION_ACCEPTED".equals(cloud.getString("result", ""))) {
                SharedPreferences saved = getSharedPreferences("app_registration_state", MODE_PRIVATE);
                boolean restored = SdkRegistrationResearch.CLIENT.equals(saved.getString("client_package", ""))
                        && !saved.getString("registration_id", "").isEmpty();
                cloud.edit().putBoolean("persisted_regid_present_on_reopen", restored).commit();
            }
            status.setText(cloud.getString("result", "UNKNOWN")); return;
        }
        Intent intent = new Intent().setComponent(new ComponentName("com.coloros.mcs",
                "com.coloros.mcs.RegistrationRequestBridge"));
        try {
            bound = bindService(intent, bridge, Context.BIND_AUTO_CREATE);
            if (!bound) status.setText("Research bridge unavailable.");
        } catch (RuntimeException e) { status.setText("Research bridge permission unavailable."); }
    }

    private void prepare() {
        String stage = "PRECONDITIONS", failure = "none", failureSite = "none";
        boolean complete = false, restored = false, signatureMatches = false, pinned = false;
        int count = 0;
        try {
            if ((getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) == 0
                    || (getApplicationInfo().flags & ApplicationInfo.FLAG_SYSTEM) != 0
                    || Process.myUid() < 10000 || !BuildConfig.RESEARCH_PROXY_HOST.isEmpty())
                throw new IllegalStateException();
            SdkRegistrationResearch.verifiedClient(this);
            pinned = true;
            String deviceId = getSharedPreferences("enrollment_state", MODE_PRIVATE).getString("device_id", "");
            if (deviceId.isEmpty() || !DeviceEnrollmentResearchActivity.deviceEnrollmentAccepted(this))
                throw new IllegalStateException();
            stage = "FIXED_SAMPLE";
            runtime = loadRuntime(this);
            stage = "OWN_DEVICE_STATE";
            Class<?> identity = runtime.loadClass("of.c");
            Object ownIdentity = identity.getMethod("d").invoke(null);
            identity.getMethod("l", String.class).invoke(ownIdentity, deviceId);
            restored = deviceId.equals(identity.getMethod("c").invoke(ownIdentity));
            if (!restored) throw new IllegalStateException();
            stage = "APP_FORM";
            JSONObject extra = new JSONObject(request.getString("extra"));
            Object raw = runtime.loadClass("nb.n").getMethod("c", String.class, String.class,
                    Context.class, String.class, JSONObject.class, int.class).invoke(null,
                    request.getString("appKey"), request.getString("appSecret"), getApplicationContext(),
                    SdkRegistrationResearch.CLIENT, extra, 0);
            if (!(raw instanceof Map<?, ?>)) throw new IllegalStateException();
            Map<String, String> checked = new java.util.HashMap<>();
            for (Map.Entry<?, ?> entry : ((Map<?, ?>) raw).entrySet()) {
                if (!(entry.getKey() instanceof String)
                        || entry.getValue() != null && !(entry.getValue() instanceof String))
                    throw new IllegalStateException();
                checked.put((String) entry.getKey(), (String) entry.getValue());
            }
            if (!deviceId.equals(checked.get("device_id")) || !request.getString("appKey").equals(checked.get("app_key")))
                throw new IllegalStateException();
            String signature = checked.remove("sign");
            signatureMatches = EnrollmentSigner.sign(checked, request.getString("appSecret")).equals(signature);
            checked.put("sign", signature);
            if (!signatureMatches) throw new IllegalStateException();
            DeviceEnrollmentForm.encode(checked);
            if (!"CN".equals(RuntimeInputsProbeActivity.discoveryProfile(runtime).get("httpdns_region_code")))
                throw new IllegalStateException();
            fields = checked;
            count = checked.size(); complete = true;
        } catch (Exception | LinkageError e) {
            Throwable cause = e;
            for (int i = 0; i < 6 && cause.getCause() != null; i++) cause = cause.getCause();
            failure = cause.getClass().getSimpleName();
            if (cause.getStackTrace().length > 0) failureSite = cause.getStackTrace()[0].getClassName()
                    + "." + cause.getStackTrace()[0].getMethodName();
        }
        getSharedPreferences("app_registration_preflight", MODE_PRIVATE).edit().clear()
                .putString("result", complete ? "APP_PREFLIGHT_COMPLETE" : "APP_PREFLIGHT_FAILED")
                .putString("stage", stage).putString("failure_class", failure)
                .putString("failure_site", failureSite)
                .putBoolean("owned_device_id_restored", restored).putBoolean("client_signature_pinned", pinned)
                .putBoolean("started_sender_authenticated", false).putBoolean("form_signature_matches", signatureMatches)
                .putInt("form_fields", count).putBoolean("network_request_sent", false)
                .putBoolean("credentials_persisted", false).commit();
        boolean ready = complete;
        runOnUiThread(() -> {
            if (!destroyed) { status.setText(ready ? "Offline app preflight complete. No request sent.\nSubmit only with explicit test authorization."
                    : "Offline preflight failed; see sanitized report."); send.setEnabled(ready); }
        });
    }

    private void submit() {
        String stage = "PRECONDITIONS", result = "APP_REGISTRATION_FAILED", failure = "none", hints = "NOT_PARSED";
        int discoveryStatus = 0, httpStatus = 0, code = Integer.MIN_VALUE;
        boolean sent = false, received = false, stored = false;
        HttpURLConnection connection = null;
        byte[] body = null;
        try {
            if (fields == null || request == null || runtime == null) throw new IllegalStateException();
            SdkRegistrationResearch.verifiedClient(this);
            stage = "HTTPS_CN_HTTPDNS";
            URL discovery = new URL((String) runtime.loadClass("com.heytap.mcs.httpdns.a").getMethod("a").invoke(null));
            if (!"https".equals(discovery.getProtocol()) || !"httpdns-push-cn.heytapmobi.com".equals(discovery.getHost()))
                throw new IllegalStateException();
            connection = (HttpURLConnection) discovery.openConnection(Proxy.NO_PROXY);
            configure(connection);
            discoveryStatus = connection.getResponseCode();
            if (discoveryStatus != 200) throw new IllegalStateException();
            String routes = read(connection.getInputStream());
            connection.disconnect(); connection = null;
            URL endpoint = new URL(HttpDnsRoutes.cnDeviceEndpoint(routes), "/api/push/client/register");
            body = AppRegistrationForm.encodeForSend(fields, request.getString("appSecret"), System.currentTimeMillis());
            stage = "HTTPS_CN_APP_REGISTRATION";
            connection = (HttpURLConnection) endpoint.openConnection(Proxy.NO_PROXY);
            configure(connection);
            connection.setRequestMethod("POST"); connection.setDoOutput(true);
            connection.setRequestProperty("Host", HttpDnsRoutes.CN_KEY);
            connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
            connection.setFixedLengthStreamingMode(body.length);
            try (java.io.OutputStream output = connection.getOutputStream()) { sent = true; output.write(body); }
            httpStatus = connection.getResponseCode();
            stage = "APP_RESPONSE";
            InputStream input = httpStatus >= 400 ? connection.getErrorStream() : connection.getInputStream();
            if (input == null) throw new IllegalStateException();
            AppRegistrationResponse parsed = AppRegistrationResponse.parse(httpStatus, read(input));
            code = parsed.code; hints = parsed.errorHints;
            received = parsed.accepted;
            if (received) {
                SharedPreferences privateState = getSharedPreferences("app_registration_state", MODE_PRIVATE);
                stored = privateState.edit().putString("registration_id", parsed.registrationId)
                        .putString("client_package", SdkRegistrationResearch.CLIENT).commit();
                stored &= parsed.registrationId.equals(privateState.getString("registration_id", ""));
            }
            result = received ? stored ? "APP_REGISTRATION_ACCEPTED" : "APP_STATE_WRITE_FAILED" : "APP_RESPONSE_NOT_ACCEPTED";
        } catch (Exception | LinkageError e) {
            Throwable cause = e;
            for (int i = 0; i < 6 && cause.getCause() != null; i++) cause = cause.getCause();
            failure = cause.getClass().getSimpleName();
        } finally {
            if (connection != null) connection.disconnect();
            if (body != null) java.util.Arrays.fill(body, (byte) 0);
            if (request != null) request.clear();
            if (fields != null) fields.clear();
            getSharedPreferences("app_registration_cloud", MODE_PRIVATE).edit().clear()
                    .putString("result", result).putString("stage", stage).putString("failure_class", failure)
                    .putInt("discovery_http_status", discoveryStatus).putInt("http_status", httpStatus)
                    .putInt("server_code", code).putString("error_word_hints", hints)
                    .putBoolean("post_body_write_started", sent).putBoolean("application_regid_received", received)
                    .putBoolean("private_state_matches", stored).putBoolean("sdk_callback_sent", false)
                    .putBoolean("started_sender_authenticated", false).putBoolean("credentials_persisted", false).commit();
            String summary = result;
            runOnUiThread(() -> { if (!destroyed) status.setText(summary); });
        }
    }

    static synchronized ClassLoader loadRuntime(Context context) throws Exception {
        if (loadedRuntime != null) return loadedRuntime;
        // Upgrade the private runtime on the worker before creating its classloader.
        if ("release".equals(BuildConfig.BUILD_TYPE)) ReleaseRuntime.prepare(context);
        else ReleaseRuntime.validate(context);
        File nativeDir = new File(context.getFilesDir(), "mcs-native-research");
        RuntimeInputsProbeActivity.requireSample(new File(nativeDir, "libheytap_mcs_cipheralgo_fixed.so"),
                1024 * 1024, RuntimeInputsProbeActivity.LIB_SHA);
        RuntimeInputsProbeActivity.requireSample(new File(nativeDir, "libmmkv.so"), 1024 * 1024,
                "a1bdce55eedb05341b0703f99d2050d497d329c03de6e5be21af8feb6254251f");
        ClassLoader runtime = new RuntimeInputsProbeActivity.OriginalCipherLoader(ReleaseRuntime.dexPath(context),
                context.getCodeCacheDir().getAbsolutePath(), nativeDir.getAbsolutePath(), context.getClassLoader());
        Class<?> base = runtime.loadClass("com.heytap.mcs.BaseApplication");
        base.getField("a").set(null, context.getApplicationContext()); base.getField("b").set(null, context.getApplicationContext());
        Class<?> log = runtime.loadClass("com.heytap.mcs.api.log.LogUtil");
        for (String method : new String[]{"setDebugs", "setD", "setE", "setI", "setV", "setW"})
            log.getMethod(method, boolean.class).invoke(null, false);
        runtime.loadClass("com.tencent.mmkv.MMKV").getMethod("i0", Context.class).invoke(null, context.getApplicationContext());
        // Android associates a loaded JNI library with its ClassLoader for the process lifetime.
        loadedRuntime = runtime;
        return runtime;
    }

    static void configure(HttpURLConnection connection) {
        connection.setConnectTimeout(15000); connection.setReadTimeout(20000);
        connection.setInstanceFollowRedirects(false);
    }

    static String read(InputStream input) throws java.io.IOException {
        try (InputStream stream = input; ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            for (int n; (n = stream.read(buffer)) != -1;) {
                if (bytes.size() + n > 1024 * 1024) throw new java.io.IOException();
                bytes.write(buffer, 0, n);
            }
            return bytes.toString(java.nio.charset.StandardCharsets.UTF_8.name());
        }
    }

    @Override public void onDestroy() {
        destroyed = true;
        if (bound) { unbindService(bridge); bound = false; }
        super.onDestroy();
    }
}
