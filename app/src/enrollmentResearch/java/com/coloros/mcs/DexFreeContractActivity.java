package com.coloros.mcs;

import android.app.Activity;
import android.os.Bundle;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeSet;

/** Optional local-sample oracle, in a separate process. Persists only field names and equality. */
public final class DexFreeContractActivity extends Activity {
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        var view = new android.widget.TextView(this); setContentView(view);
        new Thread(() -> {
            String stage = "LOAD", result = "FAILED", failure = "none", deviceDiff = "", appDiff = "", metaDiff = "";
            String shapes = "", routeDiff = "";
            boolean routing = false, aes = false, des = false, metadata = false, wire = false;
            try {
                ClassLoader original = AppRegistrationResearchActivity.loadRuntime(this);
                stage = "DEVICE_FIELDS";
                var raw = (Map<?, ?>) original.loadClass("ic.a").getMethod("b", android.content.Context.class, Map.class)
                        .invoke(null, getApplicationContext(), Map.of("device_id", ""));
                Class<?> cipher = original.loadClass("com.heytap.mcs.cipher.McsCipher");
                Map<String, String> own = PushInputs.device(this,
                        (String) cipher.getMethod("getOrigApiKey").invoke(null),
                        (String) cipher.getMethod("getOrigApiSecret").invoke(null), Long.parseLong((String) raw.get("timestamp")));
                deviceDiff = diff(raw, own, java.util.Set.of("sign", "client_id"));
                for (String field : new String[]{"imei", "DUID", "OUID", "operator", "wifi_mac_address"}) {
                    Object value = raw.get(field);
                    shapes += field + ":" + (value == null ? "null" : "".equals(value) ? "empty" : "null".equals(value) ? "null_literal" : "000000000000000".equals(value) ? "unavailable_zeros" : "02:00:00:00:00:00".equals(value) ? "android_mask" : "nonempty") + ",";
                }
                own.clear();
                stage = "APP_FIELDS";
                Bundle request = new Bundle(); request.putString("appPackage", getPackageName());
                request.putString("appKey", "synthetic-key"); request.putString("appSecret", "synthetic-secret");
                request.putString("extra", "{}");
                var rawApp = (Map<?, ?>) original.loadClass("nb.n").getMethod("c", String.class, String.class,
                        android.content.Context.class, String.class, org.json.JSONObject.class, int.class)
                        .invoke(null, "synthetic-key", "synthetic-secret", getApplicationContext(), getPackageName(), new org.json.JSONObject(), 0);
                own = PushInputs.application(this, request, Long.parseLong((String) rawApp.get("timestamp")));
                appDiff = diff(rawApp, own, java.util.Set.of("sign", "extra"));
                if (!new org.json.JSONObject((String) rawApp.get("extra")).toString().equals(new org.json.JSONObject(own.get("extra")).toString())) appDiff += "extra,";
                own.clear(); request.clear();
                stage = "METADATA";
                var method = IndependentSessionResearch.class.getDeclaredMethod("metadata", android.content.Context.class, ClassLoader.class);
                method.setAccessible(true);
                byte[] rawMetadata = (byte[]) method.invoke(null, this, original), ownMetadata = PushInputs.metadata(this);
                metadata = Arrays.equals(rawMetadata, ownMetadata);
                Class<?> model = original.loadClass("com.heytap.push.proto.PushProto$ConnectionMetaData");
                Object a = model.getMethod("parseFrom", byte[].class).invoke(null, rawMetadata);
                Object b = model.getMethod("parseFrom", byte[].class).invoke(null, ownMetadata);
                for (String field : new String[]{"TimezoneCode", "RegionCode", "NetworkType", "LocationX", "LocationY", "Province", "City", "WifiSsid", "District", "IsReset", "ResetTime", "McsVersion", "Model", "Duid", "Ouid", "OsVersion", "Sleep", "Imei", "UserId", "Brand"}) {
                    if (!java.util.Objects.equals(model.getMethod("get" + field).invoke(a), model.getMethod("get" + field).invoke(b))) metaDiff += field + ",";
                }
                String[] stringFields = {"TimezoneCode", "RegionCode", "NetworkType", "LocationX", "LocationY", "Province", "City", "WifiSsid", "District", null, "ResetTime", "McsVersion", "Model", "Duid", "Ouid", null, null, "OsVersion", null, "Imei", null, "Brand"};
                Map<Integer, String> explicit = new HashMap<>();
                for (int i = 0; i < stringFields.length; i++) if (stringFields[i] != null)
                    explicit.put(i + 1, (String) model.getMethod("get" + stringFields[i]).invoke(a));
                byte[] syntheticEncoded = ConnectionMetadata.encode(explicit,
                        (Boolean) model.getMethod("getIsReset").invoke(a), (Integer) model.getMethod("getSleep").invoke(a),
                        (Integer) model.getMethod("getUserId").invoke(a));
                wire = Arrays.equals(rawMetadata, syntheticEncoded); Arrays.fill(syntheticEncoded, (byte) 0); explicit.clear();
                Arrays.fill(rawMetadata, (byte) 0); Arrays.fill(ownMetadata, (byte) 0);
                stage = "ROUTING";
                String url = (String) original.loadClass("com.heytap.mcs.httpdns.a").getMethod("a").invoke(null);
                var rawUri = android.net.Uri.parse(url); var ownUri = android.net.Uri.parse(PushInputs.discovery(this).toString());
                routing = rawUri.getHost().equals(ownUri.getHost());
                for (String field : rawUri.getQueryParameterNames()) {
                    boolean same = java.util.Objects.equals(rawUri.getQueryParameter(field), ownUri.getQueryParameter(field));
                    routing &= same; if (!same) routeDiff += field + ",";
                }
                stage = "CALLBACK";
                var encrypt = original.loadClass("com.heytap.mcs.cipher.CryptoUtil").getMethod("sdkEncrypt", String.class, boolean.class);
                aes = des = true;
                byte[] key = java.util.Base64.getDecoder().decode("isvrbeT7qUywVEZ1Ia0/aUVA/TcFaeV0wC8qFLc8rg4=");
                try {
                    for (String plain : new String[]{"a", "测试😀", "x".repeat(100)}) {
                        byte[] decoded = SdkCallbackFrame.decrypt(key, (String) encrypt.invoke(null, plain, true));
                        aes &= plain.equals(new String(decoded, java.nio.charset.StandardCharsets.UTF_8)); Arrays.fill(decoded, (byte) 0);
                        des &= SdkCallbackCrypto.encrypt(plain, false).equals(encrypt.invoke(null, plain, false));
                    }
                } finally { Arrays.fill(key, (byte) 0); }
                result = "COMPARED";
            } catch (Exception | LinkageError error) {
                Throwable cause = error;
                for (int i = 0; i < 6 && cause.getCause() != null; i++) cause = cause.getCause();
                failure = cause.getClass().getSimpleName();
            }
            getSharedPreferences("dex_free_contract", 0).edit().clear().putString("result", result).putString("stage", stage)
                    .putString("failure_class", failure).putString("device_field_differences", deviceDiff)
                    .putString("application_field_differences", appDiff).putString("metadata_field_differences", metaDiff)
                    .putString("original_field_shapes", shapes).putString("routing_field_differences", routeDiff)
                    .putBoolean("metadata_wire_equal", wire).putBoolean("metadata_equal", metadata).putBoolean("routing_equal", routing)
                    .putBoolean("callback_aes", aes).putBoolean("callback_des", des).putBoolean("network_sent", false).commit();
            String summary = result; runOnUiThread(() -> view.setText(summary));
        }, "local-dex-oracle").start();
    }
    private static String diff(Map<?, ?> a, Map<?, ?> b, java.util.Set<String> ignored) {
        TreeSet<String> fields = new TreeSet<>();
        for (Object key : a.keySet()) fields.add((String) key);
        for (Object key : b.keySet()) fields.add((String) key);
        StringBuilder differences = new StringBuilder();
        for (String field : fields) if (!ignored.contains(field) && !java.util.Objects.equals(a.get(field), b.get(field))) differences.append(field).append(',');
        return differences.toString();
    }
}
