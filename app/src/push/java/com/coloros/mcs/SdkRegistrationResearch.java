package com.coloros.mcs;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.SystemClock;
import java.security.MessageDigest;

/** One pinned research client. A matching target is NOT authentication of a started-service sender. */
public final class SdkRegistrationResearch {
    static final String CLIENT = "com.wzn556.notifyme";
    static final String CLIENT_CERT = "6eda1d3f4e8566723e2871fafec66484a0c13e9d42fb24e61a7d93cd06263f85";
    private static Bundle pending;
    private static long receivedAt;

    private SdkRegistrationResearch() {}

    static long clientVersion(PackageInfo info) {
        if (android.os.Build.VERSION.SDK_INT < 28) throw new IllegalStateException();
        return info.getLongVersionCode();
    }

    static String[] clientProfile(long version) {
        if (version == 84) return new String[]{
                "944a05035a50c9e78f94cd131252f8019036a8e997480170c6546298988b9ef1",
                "y8.f", "y8.d", "u8.a"};
        if (version == 86) return new String[]{
                "c81e1238a654d2bbb53a7884d0f84a6aa0aa8c3979be5fd29f23b7d548f82d53",
                "z8.f", "z8.d", "v8.a"};
        throw new IllegalStateException("CLIENT_VERSION");
    }

    static void configureLauncher(android.content.Intent launcher, long version) {
        clientProfile(version);
        launcher.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK
                | android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK);
        // Only 6.1 needs the verified API 32 settings-screen workaround.
        if (version == 84)
            launcher.putExtra("android-support-nav:controller:deepLinkIds", new int[]{0, 2131296697});
    }

    static PackageInfo verifiedClient(Context context) throws Exception {
        if (android.os.Build.VERSION.SDK_INT < 28) throw new IllegalStateException();
        PackageInfo info = context.getPackageManager().getPackageInfo(CLIENT,
                PackageManager.GET_SIGNING_CERTIFICATES);
        clientProfile(clientVersion(info));
        if (info.signingInfo == null
                || info.signingInfo.getApkContentsSigners().length != 1) throw new IllegalStateException();
        byte[] digest = MessageDigest.getInstance("SHA-256")
                .digest(info.signingInfo.getApkContentsSigners()[0].toByteArray());
        StringBuilder hex = new StringBuilder();
        for (byte b : digest) hex.append(String.format(java.util.Locale.ROOT, "%02x", b & 255));
        if (!CLIENT_CERT.equals(hex.toString())) throw new IllegalStateException();
        return info;
    }

    static Bundle checkedRequest(Bundle input) {
        if (input == null || !(input.get("type") instanceof Integer) || input.getInt("type") != 12289)
            throw new IllegalArgumentException("COMMAND");
        String appPackage = input.getString("appPackage", "");
        if (!appPackage.matches("[A-Za-z][A-Za-z0-9_]*(?:\\.[A-Za-z0-9_]+)+"))
            throw new IllegalArgumentException("TARGET");
        Object userIdentifier = input.get("userIdentifier");
        // MCS SDK 2.1.0 (used by QQ) omits this field; absence means the primary profile.
        if (userIdentifier != null
                && (!(userIdentifier instanceof Integer) || input.getInt("userIdentifier") != 0))
            throw new IllegalArgumentException("PROFILE");
        Bundle result = new Bundle();
        result.putInt("type", 12289);
        result.putInt("userIdentifier", 0); // shortcut: this pinned primary-profile test only.
        result.putString("appPackage", appPackage);
        for (String field : new String[]{"appKey", "appSecret", "extra", "sdkVersion"}) {
            Object value = input.get(field);
            int limit = "extra".equals(field) ? 65536 : 4096;
            if (!(value instanceof String) || ((String) value).isEmpty() || ((String) value).length() > limit)
                throw new IllegalArgumentException("FIELD_" + field);
            result.putString(field, (String) value);
        }
        if (!result.getString("sdkVersion").matches("[0-9]+\\.[0-9]+(?:\\.[0-9]+){0,2}"))
            throw new IllegalArgumentException("SDK_VERSION");
        // The SDK writes version metadata to extra; params is a separate optional command argument.
        try { new org.json.JSONObject(result.getString("extra")); }
        catch (org.json.JSONException e) { throw new IllegalArgumentException("FIELD_extra"); }
        return result;
    }

    // Sync persistence is intentional: state must survive a process exit before proceeding.
    @android.annotation.SuppressLint("ApplySharedPref")
    public static synchronized void offer(Context context, Bundle input) {
        String result = "REQUEST_REJECTED";
        String sdkVersion = "none";
        String stage = "REQUEST_SCHEMA", schema = "UNCLASSIFIED";
        try {
            Bundle checked = checkedRequest(input);
            stage = "PINNED_CLIENT";
            context.getPackageManager().getPackageInfo(checked.getString("appPackage"), 0);
            if (pending == null || SystemClock.elapsedRealtime() - receivedAt > 120000) {
                stage(checked);
                result = "REQUEST_STAGED_IN_MEMORY";
                sdkVersion = checked.getString("sdkVersion");
            } else result = "PENDING_REQUEST_PRESERVED";
        } catch (Exception ignored) {
            // Never expose parser/signature exceptions, credentials or incoming extras.
            if ("REQUEST_SCHEMA".equals(stage) && java.util.Arrays.asList("COMMAND", "TARGET", "PROFILE",
                    "FIELD_appKey", "FIELD_appSecret", "FIELD_extra", "FIELD_sdkVersion", "SDK_VERSION")
                    .contains(ignored.getMessage())) schema = ignored.getMessage();
        }
        ServiceEventLog.record(context, result);
        context.getSharedPreferences("sdk_registration_research", Context.MODE_PRIVATE).edit().clear()
                .putString("result", result).putString("sdk_version", sdkVersion)
                .putString("stage", stage).putString("schema_status", schema)
                .putBoolean("started_sender_authenticated", false)
                .putBoolean("credentials_persisted", false).putBoolean("network_request_sent", false)
                .putLong("elapsed_ms", SystemClock.elapsedRealtime()).commit();
    }

    static synchronized Bundle take() {
        Bundle result = pending;
        pending = null;
        return result != null && SystemClock.elapsedRealtime() - receivedAt <= 120000 ? result : null;
    }

    static synchronized void stage(Bundle checked) {
        pending = checked;
        receivedAt = SystemClock.elapsedRealtime();
        long deadlineSource = receivedAt;
        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {
            synchronized (SdkRegistrationResearch.class) {
                if (receivedAt == deadlineSource) pending = null;
            }
        }, 120000);
    }
}
