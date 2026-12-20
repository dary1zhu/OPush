package com.coloros.mcs;

import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;
import org.json.JSONObject;

/** Explicit protocol inputs from this installation; no original Java runtime. */
final class PushInputs {
    // OEM region/ROM fields are not exposed through the public Build API.
    @android.annotation.SuppressLint("PrivateApi")
    static String property(String name, String fallback) {
        try {
            String value = (String) Class.forName("android.os.SystemProperties")
                    .getMethod("get", String.class, String.class).invoke(null, name, fallback);
            return value == null ? fallback : value;
        } catch (ReflectiveOperationException | RuntimeException ignored) { return fallback; }
    }
    static String market() { return property("ro.vendor.oplus.regionmark", property("ro.oplus.regionmark", "")); }
    static String userRegion() { return property("persist.sys.oplus.region", Locale.getDefault().getCountry()); }
    static String region() { return market().isEmpty() ? userRegion() : market(); }
    static ServiceRegion serviceRegion(Context context) { return ServiceRegion.current(context); }
    static String brand() { return property("ro.product.brand.sub", "").isEmpty() ? Build.BRAND : property("ro.product.brand.sub", ""); }
    static String osVersion() { return property("ro.build.version.oplusrom", "V1.0.0"); }
    static String model() { return property("ro.product.model", Build.MODEL); }
    static int userId() { return android.os.Process.myUid() / 100000; }
    static long userSerial(Context c) {
        var users = c.getSystemService(android.os.UserManager.class);
        return users == null ? 0 : users.getSerialNumberForUser(android.os.Process.myUserHandle());
    }
    static String network(Context c) {
        var manager = c.getSystemService(ConnectivityManager.class);
        var caps = manager == null ? null : manager.getNetworkCapabilities(manager.getActiveNetwork());
        if (caps == null) return "UNKNOWN";
        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return "WIFI";
        if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) return "UNKNOWN";
        try {
            var active = manager.getActiveNetworkInfo();
            int type = active == null ? 0 : active.getSubtype();
            return switch (type) {
                case 1, 2, 4, 7, 11 -> "2G";
                case 3, 5, 6, 8, 9, 10, 12, 14, 15 -> "3G";
                case 13, 19 -> "4G";
                case 20 -> "5G";
                default -> "UNKNOWN";
            };
        } catch (RuntimeException unavailable) { return "UNKNOWN"; }
    }
    static String wifi(Context c) {
        try {
            var manager = c.getApplicationContext().getSystemService(android.net.wifi.WifiManager.class);
            var info = manager == null ? null : manager.getConnectionInfo();
            return info == null ? "" : info.getSSID();
        } catch (RuntimeException unavailable) { return ""; }
    }
    static String deviceId(Context c) { return c.getSharedPreferences("enrollment_state", 0).getString("device_id", ""); }
    static String identifier(Context c, String type) {
        return com.coloros.mcs.identity.IdentifierStore.get(c, android.os.Process.myUid(), c.getPackageName(), "", type);
    }
    static String operator(Context c) {
        try {
            var manager = c.getSystemService(android.telephony.TelephonyManager.class);
            return manager == null ? "" : manager.getNetworkOperatorName();
        } catch (RuntimeException unavailable) { return ""; }
    }
    // Retained for wire compatibility; on current Android versions this generally returns a placeholder.
    @android.annotation.SuppressLint("HardwareIds")
    static String wifiMac(Context c) {
        try {
            var manager = c.getApplicationContext().getSystemService(android.net.wifi.WifiManager.class);
            var info = manager == null ? null : manager.getConnectionInfo();
            return info == null ? "" : info.getMacAddress();
        } catch (RuntimeException unavailable) { return ""; }
    }
    static URL discovery(Context c) throws Exception {
        return discovery(c, serviceRegion(c));
    }
    static URL discovery(Context c, ServiceRegion region) throws Exception {
        String hash = McsSessionMaterial.hex(MessageDigest.getInstance("SHA-256")
                .digest(deviceId(c).getBytes(StandardCharsets.UTF_8)), false);
        var query = new android.net.Uri.Builder().scheme("https").authority(region.httpDnsHost)
                .path("/getdns/v1").appendQueryParameter("region_code", userRegion())
                .appendQueryParameter("region_mark", region.code)
                .appendQueryParameter("mcs_version", Integer.toString(BuildConfig.MCS_VERSION_CODE))
                .appendQueryParameter("netType", network(c)).appendQueryParameter("brand", brand())
                .appendQueryParameter("deviceId", hash).appendQueryParameter("vaid", identifier(c, "DUID"));
        return new URL(query.build().toString());
    }
    static Map<String, String> device(Context c, String key, String secret, long now) throws Exception {
        Map<String, String> fields = new HashMap<>();
        for (String name : new String[]{"imei", "wifi_mac_address", "baseband_version", "operator", "pcb_number",
                "DUID", "OUID", "GUID", "ltp_token", "fcm_token"}) fields.put(name, "");
        fields.put("app_key", key); fields.put("api_version", "1.0"); fields.put("timestamp", Long.toString(now));
        fields.put("brand", brand()); fields.put("model", model()); fields.put("android_version", Build.VERSION.RELEASE);
        fields.put("os_version", osVersion()); fields.put("rom_version", property("ro.build.display.id", "ROM"));
        fields.put("region_code", serviceRegion(c).code);
        fields.put("region_market", market()); fields.put("region_user", userRegion());
        fields.put("ota_version", property("ro.build.version.ota", "")); fields.put("kernel_version", "");
        fields.put("language", Locale.getDefault().getLanguage()); fields.put("mcs_version", BuildConfig.MCS_VERSION_NAME);
        fields.put("region_mark", market()); fields.put("persistent_region_mark", region());
        fields.put("user_id", Integer.toString(userId())); fields.put("user_serial_number", Long.toString(userSerial(c)));
        var state = c.getSharedPreferences("push_inputs", 0);
        String client = state.getString("client_id", "");
        if (client.isEmpty()) {
            client = java.util.UUID.randomUUID().toString();
            if (!state.edit().putString("client_id", client).commit()) throw new IllegalStateException("INPUT_STATE");
        }
        fields.put("client_id", client); fields.put("device_id", deviceId(c));
        fields.put("DUID", identifier(c, "DUID")); fields.put("OUID", identifier(c, "OUID"));
        // Protocol absence marker observed without phone permission; never a substituted device IMEI.
        fields.put("imei", "000000000000000");
        fields.put("operator", operator(c)); fields.put("wifi_mac_address", wifiMac(c));
        fields.put("sign_method", "md5"); fields.put("sign", EnrollmentSigner.sign(fields, secret));
        return fields;
    }
    static Map<String, String> application(Context c, android.os.Bundle request, long now) throws Exception {
        String target = request.getString("appPackage");
        JSONObject extra = new JSONObject(request.getString("extra"));
        extra.put("androidVersion", Build.VERSION.SDK_INT); extra.put("osVersion", osVersion());
        extra.put("targetValue", c.getPackageManager().getApplicationInfo(target, 0).targetSdkVersion);
        Map<String, String> fields = new HashMap<>();
        fields.put("app_key", request.getString("appKey")); fields.put("api_version", "1.0");
        fields.put("timestamp", Long.toString(now)); fields.put("extra", extra.toString());
        fields.put("device_id", deviceId(c)); fields.put("brand", brand());
        fields.put("region_code", serviceRegion(c).code);
        fields.put("region_market", market()); fields.put("region_user", userRegion()); fields.put("userId", "0");
        fields.put("sign_method", "md5"); fields.put("sign", EnrollmentSigner.sign(fields, request.getString("appSecret")));
        return fields;
    }
    static byte[] metadata(Context c) throws Exception {
        Map<Integer, String> fields = new HashMap<>();
        int offset = TimeZone.getDefault().getRawOffset() / 60000;
        fields.put(1, String.format(Locale.ROOT, "GMT%s%02d:%02d", offset < 0 ? "-" : "+", Math.abs(offset) / 60, Math.abs(offset) % 60));
        fields.put(2, serviceRegion(c).code); fields.put(3, network(c));
        for (int f : new int[]{4, 5, 6, 7, 9, 14, 15, 20}) fields.put(f, "");
        fields.put(8, wifi(c)); fields.put(11, "0"); fields.put(12, BuildConfig.MCS_VERSION_NAME); fields.put(13, model());
        fields.put(18, osVersion()); fields.put(22, brand());
        fields.put(14, identifier(c, "DUID")); fields.put(15, identifier(c, "OUID"));
        fields.put(20, "000000000000000");
        return ConnectionMetadata.encode(fields, true, 0, userId());
    }
}
