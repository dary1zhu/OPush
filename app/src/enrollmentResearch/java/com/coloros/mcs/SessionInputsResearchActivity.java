package com.coloros.mcs;

import android.app.Activity;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.os.Bundle;
import android.os.Process;
import android.widget.TextView;
import java.util.Arrays;

/** Own-UID offline handshake construction. No sockets, registration or client callbacks. */
public final class SessionInputsResearchActivity extends Activity {
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        TextView view = new TextView(this);
        view.setText("Checking own CN session inputs offline. No connection will be opened.");
        setContentView(view);
        new Thread(() -> {
            String result = inspect(this);
            runOnUiThread(() -> view.setText(result + "\nNo connection or message sent."));
        }, "session-inputs-preflight").start();
    }

    static String inspect(Context context) {
        try (Prepared prepared = prepare(context)) { return prepared.result; }
    }

    static final class Prepared extends PreparedSession {
        final ClassLoader runtime;
        Prepared(String result, byte[] frame, ClassLoader runtime) { this(result, frame, runtime, null); }
        Prepared(String result, byte[] frame, ClassLoader runtime, byte[] key) {
            super(result, frame, key); this.runtime = runtime;
        }
    }

    static Prepared prepare(Context context) {
        return prepare(context, false);
    }

    static Prepared prepareLegacy(Context context) {
        return prepare(context, true);
    }

    private static Prepared prepare(Context context, boolean legacy) {
        var report = context.getSharedPreferences(legacy ? "session_legacy_inputs_preflight"
                : "session_inputs_preflight", MODE_PRIVATE);
        report.edit().clear().putString("result", "RUNNING").commit();
        String result = "SESSION_INPUTS_FAILED", stage = "PRECONDITIONS", failure = "none", site = "none";
        boolean restored = false, cacheMatches = false, cn = false, envelopePresent = false;
        boolean complete = false, frameMatches = false, envelopeBlock = false;
        int envelopeHexLength = -1;
        boolean[] present = new boolean[7];
        byte[] encoded = null;
        ClassLoader runtime = null;
        String[] fields = new String[7];
        try {
            int flags = context.getApplicationInfo().flags;
            var contract = context.getSharedPreferences("connect_contract_preflight", MODE_PRIVATE);
            if ((flags & ApplicationInfo.FLAG_DEBUGGABLE) == 0
                    || (flags & ApplicationInfo.FLAG_SYSTEM) != 0 || Process.myUid() < 10000
                    || !"CONNECT_CONTRACT_MATCH".equals(contract.getString("result", ""))
                    || contract.getInt("connect_frame_cases", 0) != 142
                    || !"5.36.4".equals(contract.getString("sample_version", "")))
                throw new IllegalStateException();
            stage = "OWN_DEVICE_STATE";
            String deviceId = context.getSharedPreferences("enrollment_state", MODE_PRIVATE)
                    .getString("device_id", "");
            if (deviceId.isEmpty() || deviceId.length() > 4096
                    || !DeviceEnrollmentResearchActivity.deviceEnrollmentAccepted(context))
                throw new IllegalStateException();
            stage = "FIXED_RUNTIME";
            runtime = AppRegistrationResearchActivity.loadRuntime(context);
            Class<?> identity = runtime.loadClass("of.c");
            Object ownIdentity = identity.getMethod("d").invoke(null);
            identity.getMethod("l", String.class).invoke(ownIdentity, deviceId);
            restored = deviceId.equals(identity.getMethod("c").invoke(ownIdentity));
            Class<?> cache = runtime.loadClass("cc.c");
            cacheMatches = deviceId.equals(cache.getMethod("s").invoke(cache.getMethod("v").invoke(null)));
            if (!restored || !cacheMatches) throw new IllegalStateException();
            stage = "CN_REGION";
            cn = "CN".equals(RuntimeInputsProbeActivity.discoveryProfile(runtime).get("httpdns_region_code"));
            if (!cn) throw new IllegalStateException();
            stage = "SESSION_ENVELOPE";
            // The original factory has an explicit empty-envelope branch; never patch native identity checks.
            String envelope = legacy ? "" : (String) runtime.loadClass("com.heytap.mcs.cipher.McsCipher")
                    .getMethod("getAESKey", Context.class).invoke(null, context.getApplicationContext());
            envelopePresent = envelope != null && !envelope.isEmpty() && envelope.length() <= 65535;
            if (!legacy && !envelopePresent) throw new IllegalStateException();
            stage = "SESSION_ENVELOPE_RSA_BLOCK";
            envelopeHexLength = envelope.length();
            // The fixed sample wraps a 16-byte key with RSA-1024; nonempty native errors are not envelopes.
            envelopeBlock = validEnvelope(envelope);
            if (!legacy && !envelopeBlock) throw new IllegalStateException();
            stage = "ORIGINAL_CONNECT_INPUTS";
            Class<?> version = runtime.loadClass("com.heytap.push.codec.mqtt.MqttVersion");
            Object packet = runtime.loadClass("xd.e").getMethod("c", version, String.class)
                    .invoke(null, version.getField("MQTT_3_1_1").get(null), envelope);
            Class<?> message = runtime.loadClass("com.heytap.push.codec.mqtt.MqttConnectMessage");
            Object payload = message.getMethod("payload").invoke(packet);
            Object header = message.getMethod("variableHeader").invoke(packet);
            String[] getters = {"clientIdentifier", "userName", "password", "apiKey",
                    "apiSecret", "digitalEnvelope", "metaData"};
            for (int i = 0; i < getters.length; i++) {
                fields[i] = (String) payload.getClass().getMethod(getters[i]).invoke(payload);
                present[i] = fields[i] != null && !fields[i].isEmpty();
            }
            if (!legacy && !present[6]) {
                // The original builder swallows metadata exceptions; identify only the source, never its value.
                for (String[] source : new String[][]{
                        {"ua.b", "j", "network_type", "context"},
                        {"com.heytap.mcs.biz.location.region.McsRegionUtil", "d", "region", ""},
                        {"ii.s", "d", "timezone", ""},
                        {"pa.c", "s", "mcs_version", "context"},
                        {"xa.a", "j", "model", ""},
                        {"of.e", "c", "duid", "context"},
                        {"of.e", "g", "ouid", "context"},
                        {"xa.a", "k", "os_version", ""},
                        {"fc.a", "i", "imei", "context"},
                        {"xa.a", "g", "brand", ""}}) {
                    stage = "METADATA_SOURCE_" + source[2];
                    Class<?> helper = runtime.loadClass(source[0]);
                    Object value = source[3].isEmpty() ? helper.getMethod(source[1]).invoke(null)
                            : helper.getMethod(source[1], Context.class).invoke(null, context.getApplicationContext());
                    if (value == null) throw new IllegalStateException();
                }
                stage = "METADATA_SOURCE_location";
                Class<?> location = runtime.loadClass("kc.a");
                Object coordinates = location.getMethod("a").invoke(location.getMethod("b").invoke(null));
                for (String method : new String[]{"a", "b", "c", "d", "e"})
                    if (coordinates.getClass().getMethod(method).invoke(coordinates) == null)
                        throw new IllegalStateException();
                stage = "METADATA_SOURCE_wifi";
                boolean omitWifi = (Boolean) runtime.loadClass("xa.a").getMethod("s", Context.class)
                        .invoke(null, context.getApplicationContext())
                        || (Boolean) runtime.loadClass("com.heytap.mcs.biz.statistics.McsStatConfig")
                        .getMethod("banWifiSsid").invoke(null);
                if (runtime.loadClass("ua.b").getMethod("d", Context.class, boolean.class)
                        .invoke(null, context.getApplicationContext(), !omitWifi) == null)
                    throw new IllegalStateException();
                stage = "METADATA_SOURCE_sleep";
                Class<?> sleep = runtime.loadClass("cb.a");
                sleep.getMethod("e").invoke(sleep.getMethod("c").invoke(null));
            }
            stage = "FIELD_RELATIONSHIPS";
            validateFields(fields, deviceId, envelope, legacy);
            int keepAlive = (Integer) header.getClass().getMethod("keepAliveTimeSeconds").invoke(header);
            int cursor = (Integer) payload.getClass().getMethod("maxMessageId").invoke(payload);
            if (keepAlive != 600) throw new IllegalStateException();
            complete = true;
            stage = "CONNECT_FRAME_MATCH";
            encoded = McsConnectFrame.encode(keepAlive, fields, cursor);
            McsConnectContract.verifyPacket(runtime, packet, encoded);
            if (legacy) {
                stage = "OPTIONAL_FIELDS_ABSENT_FRAME_MATCH";
                Arrays.fill(encoded, (byte) 0);
                for (int i = 3; i < fields.length; i++) fields[i] = null;
                encoded = McsConnectFrame.encode(keepAlive, fields, cursor);
                McsConnectContract.verifyFields(runtime, fields, keepAlive, cursor);
            }
            frameMatches = true;
            result = "SESSION_INPUTS_READY";
        } catch (Exception | LinkageError e) {
            Throwable cause = e;
            for (int i = 0; i < 6 && cause.getCause() != null; i++) cause = cause.getCause();
            failure = cause.getClass().getSimpleName();
            if (cause.getStackTrace().length > 0)
                site = cause.getStackTrace()[0].getClassName() + "." + cause.getStackTrace()[0].getMethodName();
        } finally {
            if (!frameMatches && encoded != null) Arrays.fill(encoded, (byte) 0);
            Arrays.fill(fields, null);
        }
        report.edit().clear().putString("result", result).putString("stage", stage)
                .putString("profile", legacy ? "LEGACY_OPTIONAL_FIELDS_ABSENT" : "ORIGINAL_NATIVE_ENVELOPE")
                .putString("failure_class", failure).putString("failure_site", site)
                .putBoolean("own_device_id_restored", restored).putBoolean("session_device_id_matches", cacheMatches)
                .putBoolean("cn_region", cn).putBoolean("session_envelope_present", envelopePresent)
                .putInt("session_envelope_hex_length", envelopeHexLength)
                .putBoolean("session_envelope_rsa_block", envelopeBlock)
                .putBoolean("connect_fields_complete", complete).putBoolean("connect_frame_matches", frameMatches)
                .putBoolean("client_identifier_present", present[0]).putBoolean("api_key_present", present[3])
                .putBoolean("api_secret_present", present[4]).putBoolean("envelope_field_present", present[5])
                .putBoolean("metadata_present", present[6])
                .putBoolean("raw_keys_exported", false).putBoolean("network_request_sent", false)
                .putBoolean("sdk_callback_sent", false).putBoolean("cloud_session_verified", false).commit();
        return new Prepared(result, frameMatches ? encoded : null, runtime);
    }

    static boolean validEnvelope(String value) {
        return value != null && value.matches("[0-9a-fA-F]{256}");
    }

    static void validateFields(String[] fields, String deviceId, String envelope, boolean legacy) {
        if (fields == null || fields.length != 7 || deviceId == null || deviceId.isEmpty()
                || fields[1] != null || fields[2] != null) throw new IllegalStateException();
        if (legacy) {
            if (!deviceId.equals(fields[0]) || !"".equals(envelope)) throw new IllegalStateException();
            for (int i : new int[]{3, 4, 5, 6})
                if (!"".equals(fields[i])) throw new IllegalStateException();
        } else {
            for (int i : new int[]{0, 3, 4, 5, 6})
                if (fields[i] == null || fields[i].isEmpty() || fields[i].length() > 65535)
                    throw new IllegalStateException();
            if (deviceId.equals(fields[0]) || !validEnvelope(envelope) || !envelope.equals(fields[5]))
                throw new IllegalStateException();
        }
    }
}
