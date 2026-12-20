package com.coloros.mcs;

import android.app.Instrumentation;
import android.os.Bundle;
import java.io.File;
import java.nio.file.Files;
import java.security.MessageDigest;
import org.json.JSONObject;

/** Same-signed local test APK. Reports only equality/status; never exports private state. */
public final class DexFreeDeviceChecks extends Instrumentation {
    private Bundle arguments;
    @Override public void onCreate(Bundle args) { super.onCreate(args); arguments = args; start(); }
    @Override public void onStart() {
        Bundle result = new Bundle();
        String stage = "START";
        try {
            var context = getTargetContext();
            String mode = arguments == null ? "probe" : arguments.getString("mode", "probe");
            File snapshot = new File(context.getFilesDir(), "dexfree-test-state.json");
            if (mode.equals("release-log-selection")) {
                stage = "RELEASE_LOG_SELECTION";
                ReleaseLogSelectionDeviceChecks.run(this, result);
            } else if (mode.equals("notification-delegation-revoke")) {
                stage = "REVOKE_FRAMEWORK_DELEGATES";
                var delegation = context.getSharedPreferences(RootNotificationDelegation.STATE, 0);
                if (RootNotificationDelegation.enabled(context)) throw new IllegalStateException("SWITCH_MUST_ALREADY_BE_OFF");
                RootNotificationDelegation.setEnabled(context, false);
                long until = android.os.SystemClock.elapsedRealtime() + 120_000L;
                while (delegation.getBoolean("revoke_pending", false) && android.os.SystemClock.elapsedRealtime() < until)
                    Thread.sleep(100);
                if (delegation.getBoolean("revoke_pending", false)
                        || !"DISABLED".equals(delegation.getString("last_status", "")))
                    throw new IllegalStateException("REVOCATION_INCOMPLETE");
                result.putBoolean("delegation_disabled", !RootNotificationDelegation.enabled(context));
                result.putBoolean("revocation_complete", true);
                result.putLong("revoked_clients", delegation.getAll().entrySet().stream()
                        .filter(entry -> entry.getKey().endsWith(".revoke_status") && "REVOKED".equals(entry.getValue())).count());
            } else if (mode.equals("sdk-discovery-baseline") || mode.equals("sdk-discovery-upgrade")) {
                MessageRoutingDeviceChecks.state(context, mode.endsWith("baseline"), result,
                        "supported-push-upgrade-v1.json");
            } else if (mode.equals("sdk-discovery")) {
                stage = "READ_ONLY_SDK_DISCOVERY";
                SupportedPushAppsDeviceChecks.run(this, result);
            } else if (mode.equals("classification-baseline") || mode.equals("classification-upgrade")) {
                MessageRoutingDeviceChecks.state(context, mode.endsWith("baseline"), result, "notification-classification-upgrade-v1.json");
            } else if (mode.equals("notification-classification")) {
                stage = "SYNTHETIC_CLASSIFICATION";
                NotificationClassificationDeviceChecks.run(context, result);
            } else if (mode.equals("message-routing-baseline") || mode.equals("message-routing-upgrade")) {
                MessageRoutingDeviceChecks.state(context, mode.endsWith("baseline"), result);
            } else if (mode.equals("message-routing-notifications")) {
                stage = "SYNTHETIC_NOTIFICATION_SLOTS";
                MessageRoutingDeviceChecks.notifications(this, result);
            } else if (mode.equals("notification-image")) {
                stage = "SYNTHETIC_NOTIFICATION_IMAGE";
                NotificationImageDeviceChecks.run(this, result);
            } else if (mode.equals("notification-image-observe")) {
                stage = "READ_ONLY_IMAGE_METADATA";
                NotificationImageDeviceChecks.observe(context, result);
            } else if (mode.equals("notification-log-observe")) {
                stage = "READ_ONLY_NOTIFICATION_LOG";
                NotificationImageDeviceChecks.logCheck(context, result);
            } else if (mode.equals("notification-glyph")) {
                stage = "ANIP_SYNTHETIC_GLYPH";
                NotificationGlyphDeviceChecks.run(this, result);
            } else if (mode.equals("sdk-baseline") || mode.equals("sdk-upgrade")) {
                SdkFeatureDeviceChecks.state(context, mode.equals("sdk-baseline"), result);
            } else if (mode.equals("sdk-features")) {
                SdkFeatureDeviceChecks.features(context, result);
            } else if (mode.equals("notification-click")) {
                stage = "SYNTHETIC_NOTIFICATION_CLICK";
                NotificationClickDeviceChecks.run(this, Integer.parseInt(arguments.getString("click-type", "4")),
                        "enabled".equals(arguments.getString("relay-enabled", "")), result);
            } else if ("baseline".equals(mode)) {
                JSONObject hashes = new JSONObject();
                int protectedCount = 0;
                File directory = new File(context.getApplicationInfo().dataDir, "shared_prefs");
                File[] files = directory.listFiles();
                if (files != null) for (File file : files) if (protectedState(file.getName()))
                    { hashes.put(file.getName(), hash(file)); protectedCount++; }
                hashes.put("_enabled", context.getSharedPreferences("release_service", 0).getBoolean("enabled", true));
                hashes.put("_captured_at_ms", System.currentTimeMillis());
                Files.write(snapshot.toPath(), hashes.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
                result.putInt("protected_state_files", protectedCount);
                result.putBoolean("baseline_saved", true);
            } else if ("fresh-enroll".equals(mode) || "sdk-fresh-enroll".equals(mode)) {
                boolean sdk = "sdk-fresh-enroll".equals(mode);
                String freshReport = sdk ? "sdk_fresh_enrollment_v1" : "dexfree_fresh_enrollment_v1";
                if (!context.getPackageName().equals(sdk ? "com.coloros.mcs.sdkvalidation" : "com.coloros.mcs.dexfreevalidation"))
                    throw new IllegalStateException("VALIDATION_PACKAGE_ONLY");
                var attempt = context.getSharedPreferences(freshReport, 0);
                if (DeviceEnrollment.accepted(context) || attempt.contains("result"))
                    throw new IllegalStateException("FRESH_ATTEMPT_ALREADY_CONSUMED");
                ReleaseRuntime.prepare(context); NativeCipher.load(context); ProtocolSelfCheck.verify();
                if (!attempt.edit().putString("result", "RUNNING").commit()) throw new IllegalStateException("ATTEMPT_COMMIT");
                stage = "FRESH_DEVICE_ENROLLMENT";
                String outcome = DeviceEnrollment.enroll(context, freshReport);
                if (!"DEVICE_ENROLLMENT_ACCEPTED".equals(outcome)) throw new IllegalStateException("ENROLLMENT");
                result.putBoolean("fresh_enrollment_accepted", true);
                stage = "FRESH_SESSION";
                verifyConnection(context);
                result.putBoolean("fresh_connack_and_pingresp", true);
                result.putBoolean("root_delegation_enabled", RootNotificationDelegation.enabled(context));
                result.putBoolean("original_dex_present", new File(context.getFilesDir(), "mcs-crypto-research/classes.dex").exists());
            } else if ("probe".equals(mode) || "probe-only".equals(mode)) {
                stage = "INSTALL_NATIVE";
                ReleaseRuntime.prepare(context);
                stage = "JNI";
                NativeCipher.load(context);
                if (NativeCipher.providerKey().length() != 22 || NativeCipher.providerSecret().length() != 22)
                    throw new IllegalStateException("PROVIDER_INPUTS");
                stage = "PROTOCOL";
                ProtocolSelfCheck.verify();
                result.putBoolean("protocol_self_check", true);
                result.putBoolean("native_without_original_dex", true);
                result.putBoolean("device_enrollment_accepted", DeviceEnrollment.accepted(context));
                if (DeviceEnrollment.accepted(context)) {
                    stage = "SESSION_INPUTS";
                    try (var prepared = SessionPreparation.prepare(context)) {
                        if (!"SESSION_INPUTS_READY".equals(prepared.result)) throw new IllegalStateException("SESSION_INPUTS");
                        result.putBoolean("session_prepared_without_original_dex", true);
                    }
                }
                if (snapshot.exists() && "probe".equals(mode)) {
                    JSONObject before = new JSONObject(new String(Files.readAllBytes(snapshot.toPath()), java.nio.charset.StandardCharsets.UTF_8));
                    long since = before.optLong("_captured_at_ms", snapshot.lastModified());
                    boolean equal = true, receiptChanged = false;
                    java.util.ArrayList<String> changed = new java.util.ArrayList<>();
                    var names = before.keys();
                    while (names.hasNext()) {
                        String name = names.next();
                        if (!name.equals("_enabled") && !name.equals("_captured_at_ms")) {
                            boolean same = before.getString(name).equals(hash(new File(context.getApplicationInfo().dataDir + "/shared_prefs", name)));
                            if (name.equals("cn_notification_receipt.xml")) {
                                // A new accepted downlink may advance the cursor and fingerprint.
                                receiptChanged = !same;
                            } else {
                                equal &= same;
                                if (!same) changed.add(name);
                            }
                        }
                    }
                    result.putBoolean("enabled_unchanged", before.getBoolean("_enabled") ==
                            context.getSharedPreferences("release_service", 0).getBoolean("enabled", true));
                    File[] reports = new File(context.getApplicationInfo().dataDir, "shared_prefs").listFiles();
                    boolean received = false, acknowledged = false, posted = false;
                    int newReports = 0, downlinkReports = 0;
                    if (reports != null) for (File file : reports) {
                        if (!file.getName().matches("cn_service_run_[0-9]+_attempt_[0-9]+\\.xml") || file.lastModified() <= since) continue;
                        newReports++;
                        var report = context.getSharedPreferences(file.getName().replace(".xml", ""), 0);
                        boolean durableAck = report.getBoolean("publish_received", false)
                                && report.getBoolean("publish_ack_written", false)
                                && report.getBoolean("cursor_committed", false);
                        // Active connections persist the post-decryption ACK checkpoint before their final summary.
                        boolean downlink = report.getBoolean("publish_decrypted_and_decoded", false) || durableAck;
                        received |= downlink;
                        acknowledged |= durableAck;
                        posted |= durableAck && report.getBoolean("notification_posted", false);
                        if (downlink) downlinkReports++;
                    }
                    boolean receiptChangeExplained = !receiptChanged || acknowledged;
                    if (!receiptChangeExplained) changed.add("cn_notification_receipt.xml");
                    result.putBoolean("protected_state_unchanged", equal && receiptChangeExplained);
                    result.putStringArrayList("changed_state_files", changed);
                    result.putBoolean("receipt_state_changed", receiptChanged);
                    result.putBoolean("receipt_change_explained_by_ack", receiptChangeExplained);
                    result.putInt("new_attempt_reports", newReports);
                    result.putInt("downlink_report_count", downlinkReports);
                    result.putBoolean("network_downlink_since_baseline", received);
                    result.putBoolean("durable_receipt_and_ack_since_baseline", acknowledged);
                    result.putBoolean("notification_posted_since_baseline", posted);
                }
                boolean oldDex = false;
                for (String name : new String[]{"classes.dex", "classes2.dex", "classes3.dex", "classes4.dex"})
                    oldDex |= new File(context.getFilesDir(), "mcs-crypto-research/" + name).exists();
                result.putBoolean("old_dex_present", oldDex);
                result.putString("callback_result", context.getSharedPreferences("registration_callback_delivery", 0).getString("result", "none"));
            } else throw new IllegalArgumentException("MODE");
            result.putString("result", "PASS");
            finish(android.app.Activity.RESULT_OK, result);
        } catch (Exception | LinkageError error) {
            result.putString("result", "FAIL"); result.putString("stage", stage);
            result.putString("failure_class", error.getClass().getSimpleName());
            finish(android.app.Activity.RESULT_CANCELED, result);
        }
    }
    private static void verifyConnection(android.content.Context context) throws Exception {
        try (var prepared = SessionPreparation.prepare(context)) {
            if (!"SESSION_INPUTS_READY".equals(prepared.result)) throw new IllegalStateException("SESSION_INPUTS");
            var discovery = (java.net.HttpURLConnection) PushInputs.discovery(context).openConnection(java.net.Proxy.NO_PROXY);
            String routes;
            try {
                PushHttp.configure(discovery);
                if (discovery.getResponseCode() != 200) throw new java.io.IOException("HTTPDNS");
                routes = PushHttp.read(discovery.getInputStream());
            } finally { discovery.disconnect(); }
            try (var socket = new java.net.Socket()) {
                socket.connect(HttpDnsRoutes.cnLongEndpointAtPort(routes, CnSessionConfig.REQUESTED_PORT), 10000);
                socket.setSoTimeout(10000);
                socket.getOutputStream().write(prepared.frame); socket.getOutputStream().flush();
                if (McsSessionResponse.connAck(socket.getInputStream()) != 0) throw new IllegalStateException("CONNACK");
                socket.getOutputStream().write(new byte[]{(byte) 0xc0, 0}); socket.getOutputStream().flush();
                for (int i = 0; i < 16; i++) {
                    try (var frame = McsInboundFrame.read(socket.getInputStream(), CnSessionConfig.MAX_PAYLOAD)) {
                        if (frame != null && frame.type == 13) return;
                    }
                }
                throw new IllegalStateException("PINGRESP");
            }
        }
    }
    private static boolean protectedState(String name) {
        return name.equals("enrollment_state.xml") || name.equals("app_registration_state.xml")
                || name.startsWith("client_registration_") || name.startsWith("release_enrollment_attempt_")
                || name.equals("registration_callback_delivery.xml") || name.equals("cn_notification_receipt.xml");
    }
    private static String hash(File file) throws Exception {
        return McsSessionMaterial.hex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file.toPath())), false);
    }
}
