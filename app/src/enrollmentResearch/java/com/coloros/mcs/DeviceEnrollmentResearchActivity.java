package com.coloros.mcs;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.os.Bundle;
import android.os.Process;
import android.widget.TextView;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/** One real device enrollment attempt, isolated from the offline provider and SDK clients. */
public final class DeviceEnrollmentResearchActivity extends Activity {
    static boolean deviceEnrollmentAccepted(Context context) {
        var saved = context.getSharedPreferences("enrollment_state", MODE_PRIVATE);
        if (saved.getBoolean("device_enrollment_accepted", false)
                && !saved.getString("device_id", "").isEmpty()) return true;
        for (String report : new String[]{"cloud_research_httpdns_diagnostic",
                "cloud_research_httpdns_diagnostic_v2"})
            if ("DEVICE_ENROLLMENT_ACCEPTED".equals(context.getSharedPreferences(report, MODE_PRIVATE)
                    .getString("result", ""))) return true;
        return false;
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        TextView view = new TextView(this);
        view.setText("Device enrollment research. No app RegID or push test.");
        android.widget.LinearLayout layout = new android.widget.LinearLayout(this);
        layout.setOrientation(android.widget.LinearLayout.VERTICAL);
        layout.addView(view);
        if ("runtimeResearch".equals(BuildConfig.BUILD_TYPE)) {
            android.widget.Button endpoint = new android.widget.Button(this);
            endpoint.setText("Start SDK registration endpoint");
            endpoint.setOnClickListener(v -> startForegroundService(new android.content.Intent(this,
                    CompatibilityService.class)));
            layout.addView(endpoint);
        }
        android.widget.Button appResearch = new android.widget.Button(this);
        appResearch.setText("Inspect NotifyMe app registration (offline)");
        appResearch.setOnClickListener(v -> startActivity(new android.content.Intent(this,
                AppRegistrationResearchActivity.class)));
        layout.addView(appResearch);
        android.widget.Button callback = new android.widget.Button(this);
        callback.setText("Inspect saved registration callback (offline)");
        callback.setOnClickListener(v -> startActivity(new android.content.Intent(this,
                RegistrationCallbackResearchActivity.class)));
        layout.addView(callback);
        android.widget.Button connect = new android.widget.Button(this);
        connect.setText("Compare 5.36.4 CONNECT frames (offline)");
        connect.setOnClickListener(v -> startActivity(new android.content.Intent(this,
                ConnectContractResearchActivity.class)));
        layout.addView(connect);
        android.widget.Button session = new android.widget.Button(this);
        session.setText("Inspect own CN session inputs (offline)");
        session.setOnClickListener(v -> startActivity(new android.content.Intent(this,
                SessionInputsResearchActivity.class)));
        layout.addView(session);
        android.widget.Button cloudSession = new android.widget.Button(this);
        cloudSession.setText("Prepare CN session attempt 19 (offline)");
        cloudSession.setOnClickListener(v -> startActivity(new android.content.Intent(this,
                CnSessionResearchActivity.class)));
        layout.addView(cloudSession);
        android.widget.Button background = new android.widget.Button(this);
        background.setText("Open CN background session");
        background.setOnClickListener(v -> startActivity(new android.content.Intent(this,
                CnServiceActivity.class)));
        layout.addView(background);
        android.widget.ScrollView scroll = new android.widget.ScrollView(this);
        scroll.addView(layout);
        setContentView(scroll);
        boolean send = getIntent().getBooleanExtra("sendEnrollment", false);
        boolean probeTransport = getIntent().getBooleanExtra("probeCnTransport", false);
        boolean recheckOffline = getIntent().getBooleanExtra("recheckOfflineInputs", false);
        boolean retryNativeFailure = getIntent().getBooleanExtra("retryAfterOfflineNativeFailure", false);
        if (send && probeTransport || recheckOffline && (send || probeTransport)) {
            view.setText("Choose one isolated enrollment, transport or offline input check.");
            return;
        }
        if (retryNativeFailure) {
            var prior = getSharedPreferences("cloud_research_httpdns_diagnostic", MODE_PRIVATE);
            if (!send || probeTransport || recheckOffline
                    || !"DEVICE_ENROLLMENT_FAILED".equals(prior.getString("result", ""))
                    || !"SAMPLE_MMKV_INITIALIZATION".equals(prior.getString("stage", ""))
                    || !"UnsatisfiedLinkError".equals(prior.getString("failure_class", ""))
                    || prior.getBoolean("post_body_write_started", true)
                    || prior.getInt("discovery_http_status", -1) != 0) {
                view.setText("No verified pre-network native failure. Prior guard preserved.");
                return;
            }
        }
        String reportName = probeTransport ? "cn_transport_probe"
                : send ? retryNativeFailure ? "cloud_research_httpdns_diagnostic_v2"
                : "cloud_research_httpdns_diagnostic"
                : recheckOffline ? "enrollment_preflight_v2" : "enrollment_preflight";
        SharedPreferences report = getSharedPreferences(reportName, MODE_PRIVATE);
        if (report.contains("result")) {
            if ("DEVICE_ENROLLMENT_ACCEPTED".equals(report.getString("result", ""))) {
                boolean restored = !getSharedPreferences("enrollment_state", MODE_PRIVATE)
                        .getString("device_id", "").isEmpty();
                report.edit().putBoolean("persisted_device_id_present_on_reopen", restored).commit();
            }
            view.setText(report.getString("result", "UNKNOWN"));
            return;
        }
        report.edit().putString("result", "RUNNING").commit();
        new Thread(() -> enroll(view, send, probeTransport, reportName), "device-enrollment").start();
    }

    private void enroll(TextView view, boolean send, boolean probeTransport, String reportName) {
        String summary = enroll(this, send, probeTransport, reportName);
        runOnUiThread(() -> view.setText(summary));
    }

    static String enroll(Context context, boolean send, boolean probeTransport, String reportName) {
        String result = "PRECONDITION_FAILED", stage = "PRECONDITIONS", failure = "none", failureSite = "none";
        int status = 0, serverCode = Integer.MIN_VALUE, fieldCount = 0;
        int discoveryStatus = 0;
        String endpointHost = "none";
        String errorHints = "NOT_PARSED";
        String sampleVersion = "none";
        String virtualHost = "none", routeMode = "none";
        boolean sent = false, receivedId = false, persisted = false;
        boolean appKeyPresent = false, signaturePresent = false;
        boolean runtimeReused = false;
        boolean sampleFilePresent = false, sampleFileSizeValid = false, sampleFileReadonly = false;
        Map<String, String> profile = java.util.Collections.emptyMap();
        boolean system = (context.getApplicationInfo().flags & ApplicationInfo.FLAG_SYSTEM) != 0;
        boolean direct = BuildConfig.RESEARCH_PROXY_HOST.isEmpty();
        HttpURLConnection connection = null;
        byte[] body = null;
        try {
            if (system || Process.myUid() < 10000
                    || ((context.getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) == 0
                        && !"release".equals(BuildConfig.BUILD_TYPE)))
                throw new IllegalStateException();
            stage = "FIXED_SAMPLES";
            File dex = new File(context.getFilesDir(), "mcs-crypto-research/classes.dex");
            sampleFilePresent = dex.isFile();
            sampleFileSizeValid = sampleFilePresent && dex.length() > 0 && dex.length() <= 8L * 1024 * 1024;
            sampleFileReadonly = sampleFilePresent && !dex.canWrite();
            File library = new File(context.getFilesDir(), "mcs-native-research/libheytap_mcs_cipheralgo_fixed.so");
            EnrollmentSample sample = EnrollmentSample.CURRENT;
            sampleVersion = sample.version;
            RuntimeInputsProbeActivity.requireSample(library, 1024 * 1024, RuntimeInputsProbeActivity.LIB_SHA);
            RuntimeInputsProbeActivity.requireSample(new File(library.getParentFile(), "libmmkv.so"), 1024 * 1024,
                    "a1bdce55eedb05341b0703f99d2050d497d329c03de6e5be21af8feb6254251f");
            stage = "SHARED_RUNTIME_INITIALIZATION";
            ClassLoader loader = AppRegistrationResearchActivity.loadRuntime(context);
            runtimeReused = loader == AppRegistrationResearchActivity.loadRuntime(context);
            if (!runtimeReused) throw new IllegalStateException();
            stage = "WORKER_SUPPLEMENTARY_INPUT";
            Class<?> cache = loader.loadClass(sample.cacheClass);
            Map<String, Object> extra = new HashMap<>();
            extra.put("device_id", cache.getMethod("C").invoke(cache.getMethod("v").invoke(null)));
            stage = "ORDINARY_CONTEXT_MAP_CONSTRUCTION";
            Object value = loader.loadClass(sample.builderClass).getMethod("b", Context.class, Map.class)
                    .invoke(null, context.getApplicationContext(), extra);
            if (!(value instanceof Map<?, ?>)) throw new IllegalStateException();
            stage = "SIGNED_REQUEST";
            Map<?, ?> fields = (Map<?, ?>) value;
            fieldCount = fields.size();
            appKeyPresent = fields.get("app_key") instanceof String && !((String) fields.get("app_key")).isEmpty();
            signaturePresent = fields.get("sign") instanceof String && !((String) fields.get("sign")).isEmpty();
            if (!appKeyPresent || !signaturePresent) throw new IllegalStateException();
            stage = "GENUINE_REGION";
            profile = RuntimeInputsProbeActivity.discoveryProfile(loader);
            if (!send && !probeTransport) {
                result = "LOCAL_PREFLIGHT_COMPLETE";
                return result;
            }
            boolean cn = "CN".equals(profile.get("httpdns_region_code"));
            if ("release".equals(BuildConfig.BUILD_TYPE) && !cn) throw new IllegalStateException("CN_ONLY");
            String discoveryHost = profile.get("httpdns_host");
            if (!(cn && ("httpdns-push-cn.heytapmobi.com".equals(discoveryHost)
                    || "httpdns.push.heytapmobi.com".equals(discoveryHost)))
                    && !("US".equals(profile.get("httpdns_region_code"))
                    && "httpdns-push.heytapmobile.com".equals(discoveryHost))) throw new IllegalStateException();
            if (probeTransport && !cn) throw new IllegalStateException();
            // Direct connection is the default; an explicit proxy stays opt-in.
            Proxy proxy = direct ? Proxy.NO_PROXY : new Proxy(Proxy.Type.HTTP,
                    new InetSocketAddress(BuildConfig.RESEARCH_PROXY_HOST, BuildConfig.RESEARCH_PROXY_PORT));
            stage = "HTTPS_HTTPDNS";
            URL discovery = new URL((String) loader.loadClass("com.heytap.mcs.httpdns.a").getMethod("a").invoke(null));
            if (!"https".equals(discovery.getProtocol()) || !discoveryHost.equals(discovery.getHost()))
                throw new IllegalStateException();
            if (probeTransport) {
                android.net.Uri.Builder publicQuery = android.net.Uri.parse(discovery.toString()).buildUpon().clearQuery();
                for (String key : new String[]{"region_code", "region_mark", "mcs_version", "netType", "brand"})
                    publicQuery.appendQueryParameter(key, profile.get("httpdns_" + key));
                publicQuery.appendQueryParameter("deviceId", "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855");
                publicQuery.appendQueryParameter("vaid", "");
                discovery = new URL(publicQuery.build().toString());
            }
            connection = (HttpURLConnection) discovery.openConnection(proxy);
            connection.setConnectTimeout(15000); connection.setReadTimeout(20000);
            connection.setInstanceFollowRedirects(false);
            discoveryStatus = connection.getResponseCode();
            if (discoveryStatus != 200) throw new IllegalStateException();
            String routes = readResponse(connection.getInputStream());
            connection.disconnect(); connection = null;
            URL endpoint;
            if (cn) {
                stage = "CN_ROUTE_CHECK";
                endpoint = HttpDnsRoutes.cnDeviceEndpoint(routes);
                virtualHost = HttpDnsRoutes.CN_KEY;
                routeMode = "httpdns_cn_route_checked";
            } else {
                endpoint = HttpDnsRoutes.deviceEndpoint(routes);
                virtualHost = HttpDnsRoutes.US_KEY;
                routeMode = "httpdns_us_backend";
            }
            endpointHost = endpoint.getHost();
            stage = probeTransport ? "HTTPS_CN_TRANSPORT" : "HTTPS_DEVICE_REGISTRATION";
            connection = (HttpURLConnection) endpoint.openConnection(proxy);
            connection.setConnectTimeout(15000); connection.setReadTimeout(20000);
            connection.setInstanceFollowRedirects(false);
            connection.setRequestProperty("Host", virtualHost);
            if (probeTransport) {
                connection.setRequestMethod("HEAD");
                status = connection.getResponseCode();
                stage = "CN_TRANSPORT_RESPONSE";
                result = status >= 200 && status < 300 ? "CN_TRANSPORT_COMPLETE" : "CN_TRANSPORT_HTTP_FAILURE";
                return result;
            }
            body = DeviceEnrollmentForm.encode(fields);
            connection.setRequestMethod("POST"); connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
            connection.setFixedLengthStreamingMode(body.length);
            try (java.io.OutputStream output = connection.getOutputStream()) {
                sent = true;
                output.write(body);
            }
            status = connection.getResponseCode();
            stage = "DEVICE_RESPONSE";
            InputStream input = status >= 400 ? connection.getErrorStream() : connection.getInputStream();
            if (input == null) throw new IllegalStateException();
            DeviceEnrollmentResponse parsed = DeviceEnrollmentResponse.parse(status, readResponse(input));
            serverCode = parsed.code;
            errorHints = parsed.errorHints;
            String id = parsed.deviceId;
            receivedId = !id.isEmpty();
            if (parsed.accepted) {
                SharedPreferences store = context.getSharedPreferences("enrollment_state", MODE_PRIVATE);
                persisted = store.edit().putString("device_id", id)
                        .putBoolean("device_enrollment_accepted", true).commit()
                        && id.equals(store.getString("device_id", ""));
                result = persisted ? "DEVICE_ENROLLMENT_ACCEPTED" : "STATE_WRITE_FAILED";
            } else result = "DEVICE_RESPONSE_NOT_ACCEPTED";
        } catch (Exception | LinkageError error) {
            result = "DEVICE_ENROLLMENT_FAILED";
            Throwable cause = error;
            for (int i = 0; i < 6 && cause.getCause() != null; i++) cause = cause.getCause();
            failure = cause.getClass().getSimpleName();
            StackTraceElement[] frames = cause.getStackTrace();
            if (frames.length > 0) failureSite = frames[0].getClassName() + "." + frames[0].getMethodName();
        } finally {
            if (connection != null) connection.disconnect();
            if (body != null) java.util.Arrays.fill(body, (byte) 0);
            SharedPreferences.Editor report = context.getSharedPreferences(reportName, MODE_PRIVATE).edit().clear()
                .putString("result", result).putString("stage", stage).putString("failure_class", failure)
                .putString("failure_site", failureSite)
                .putBoolean("sample_file_present", sampleFilePresent)
                .putBoolean("sample_file_size_valid", sampleFileSizeValid)
                .putBoolean("sample_file_readonly", sampleFileReadonly)
                .putInt("http_status", status).putInt("server_code", serverCode).putInt("request_fields", fieldCount)
                .putInt("discovery_http_status", discoveryStatus).putString("endpoint_host", endpointHost)
                .putString("virtual_host", virtualHost).putString("routing_mode", routeMode)
                .putBoolean("public_transport_probe", probeTransport)
                .putBoolean("discovery_uses_private_identity", send)
                .putString("connection_mode", direct ? "direct" : "http_proxy")
                .putString("sample_version", sampleVersion)
                .putString("error_word_hints", errorHints)
                .putBoolean("app_key_present", appKeyPresent).putBoolean("signature_present", signaturePresent)
                .putBoolean("runtime_loader_reused", runtimeReused)
                .putBoolean("post_body_write_started", sent).putBoolean("device_id_received", receivedId)
                .putBoolean("private_state_matches", persisted).putBoolean("system_app", system)
                .putInt("uid", Process.myUid()).putBoolean("identity_checks_modified", false)
                .putString("application_regid", "NOT TESTED").putString("push_delivery", "NOT TESTED");
            for (Map.Entry<String, String> field : profile.entrySet()) report.putString(field.getKey(), field.getValue());
            report.commit();
        }
        return result;
    }

    private static String readResponse(InputStream input) throws java.io.IOException {
        ByteArrayOutputStream response = new ByteArrayOutputStream();
        try (InputStream source = input) {
            byte[] buffer = new byte[8192];
            for (int count; (count = source.read(buffer)) != -1;) {
                if (response.size() + count > 1024 * 1024) throw new java.io.IOException();
                response.write(buffer, 0, count);
            }
        }
        return new String(response.toByteArray(), StandardCharsets.UTF_8);
    }
}
