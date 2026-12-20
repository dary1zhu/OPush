package com.coloros.mcs;

import android.content.Context;
import android.content.SharedPreferences;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/** Per-client registration state; package names are data, never a framework allowlist. */
final class ClientRegistrationStore {
    private ClientRegistrationStore() {}

    static String key(String appPackage) throws Exception {
        if (appPackage == null || !appPackage.matches("[A-Za-z][A-Za-z0-9_]*(?:\\.[A-Za-z0-9_]+)+"))
            throw new IllegalArgumentException("TARGET");
        byte[] digest = MessageDigest.getInstance("SHA-256")
                .digest(appPackage.getBytes(StandardCharsets.UTF_8));
        return "client_registration_" + McsSessionMaterial.hex(digest, false).substring(0, 24);
    }

    static SharedPreferences state(Context context, String appPackage) throws Exception {
        return state(context, appPackage, "");
    }

    static String key(String app, String mini) throws Exception {
        if (mini.isEmpty()) return key(app);
        key(mini);
        return key(app) + "_" + SdkRequest.hash(mini).substring(0, 24);
    }

    static synchronized SharedPreferences state(Context context, String app, String mini) throws Exception {
        SharedPreferences state = context.getSharedPreferences(key(app, mini), 0);
        if (state.getInt("schema_version", 0) < 2) {
            var edit = state.edit().putString("client_package", app).putString("mini_program", mini);
            if (mini.isEmpty() && SdkRegistrationResearch.CLIENT.equals(app)
                    && !state.contains("registration_id") && !state.getBoolean("unregistered", false)) {
                var old = context.getSharedPreferences("app_registration_cloud", 0);
                String id = context.getSharedPreferences("app_registration_state", 0).getString("registration_id", "");
                if ("APP_REGISTRATION_ACCEPTED".equals(old.getString("result", "")) && AppRegistrationResponse.validId(id))
                    edit.putString("registration_id", id).putString("result", "APP_REGISTRATION_ACCEPTED");
            }
            if (!edit.commit() || !state.edit().putInt("schema_version", 2).commit())
                throw new IllegalStateException("MIGRATION_COMMIT");
        }
        return state;
    }

    static boolean accepted(Context context, String app, String mini) throws Exception {
        var current = state(context, app, mini);
        return "APP_REGISTRATION_ACCEPTED".equals(current.getString("result", ""))
                && !current.getBoolean("cloud_unregistration_confirmed", false);
    }

    static String registrationId(Context context, String app, String mini) throws Exception {
        String id = state(context, app, mini).getString("registration_id", "");
        if (!AppRegistrationResponse.validId(id)) throw new IllegalStateException("REGISTRATION_ID");
        return id;
    }

    static synchronized void authorize(Context context, SdkRequest request, int caller) throws Exception {
        request.verifyCaller(context, caller);
        var state = state(context, request.app, request.mini);
        if (!accepted(context, request.app, request.mini)
                && !(request.command == 12290 && (state.getBoolean("unregistered", false)
                        || state.getBoolean("cloud_unregistration_confirmed", false))))
            throw new IllegalStateException("NOT_REGISTERED");
        String fingerprint = request.credentialFingerprint(), signer = request.signer(context);
        String pinned = state.getString("credential_fingerprint", "");
        if (pinned.isEmpty()) {
            if (caller < 0 && !registrationId(context, request.app, request.mini)
                    .equals(request.fields.getString("registerID"))) throw new SecurityException("LEGACY_AUTH_REQUIRED");
            if (!state.edit().putString("credential_fingerprint", fingerprint).putString("signer", signer).commit())
                throw new IllegalStateException("STATE");
        } else if (!pinned.equals(fingerprint) || !signer.equals(state.getString("signer", "")))
            throw new SecurityException("IDENTITY_CHANGED");
    }

    static synchronized void deleteMissingClient(Context context, String app, String mini,
            String expectedRegistrationId) throws Exception {
        var current = context.getSharedPreferences(key(app, mini), Context.MODE_PRIVATE);
        if (!app.equals(current.getString("client_package", ""))
                || !mini.equals(current.getString("mini_program", ""))
                || !current.getString("registration_id", "").equals(expectedRegistrationId)
                || verifyInstalled(context, app, mini)) {
            throw new IllegalStateException("CLIENT_CHANGED");
        }
        if (!current.edit().clear().putInt("schema_version", 2)
                .putString("signer", current.getString("signer", ""))
                .putString("credential_fingerprint", current.getString("credential_fingerprint", ""))
                .commit()) throw new IllegalStateException("STATE");
    }

    static synchronized void remove(Context context, String app, String mini) throws Exception {
        java.io.File dir = new java.io.File(context.getApplicationInfo().dataDir, "shared_prefs");
        java.util.Set<String> names = new java.util.HashSet<>();
        names.add(key(app, mini));
        java.io.File[] files = dir.listFiles((d, n) -> n.startsWith(keyPrefix(app)) && n.endsWith(".xml"));
        if (mini.isEmpty() && files != null) for (var file : files) names.add(file.getName().replaceFirst("\\.xml$", ""));
        for (String name : names) {
            var state = context.getSharedPreferences(name, 0);
            String credentials = state.getString("credential_fingerprint", ""), signer = state.getString("signer", "");
            if (!state.edit().clear().putBoolean("unregistered", true).putInt("schema_version", 2)
                    .putString("credential_fingerprint", credentials).putString("signer", signer)
                    .putString("client_package", app).commit()) throw new IllegalStateException("STATE");
        }
    }

    /** False means the registered package is no longer visible; signer changes still fail hard. */
    static boolean verifyInstalled(Context context, String app, String mini) throws Exception {
        String pinned = state(context, app, mini).getString("signer", "");
        try {
            context.getPackageManager().getApplicationInfo(app, 0);
        } catch (android.content.pm.PackageManager.NameNotFoundException missing) {
            return false;
        }
        if (pinned.isEmpty()) return true;
        android.os.Bundle b = new android.os.Bundle(); b.putInt("type", 12306); b.putString("appPackage", app);
        String installed;
        try {
            installed = new SdkRequest(b).signer(context);
        } catch (android.content.pm.PackageManager.NameNotFoundException missing) {
            return false;
        }
        if (!pinned.equals(installed)) throw new SecurityException("SIGNER_CHANGED");
        return true;
    }

    static synchronized void markTargetMissing(Context context, String app, String mini) throws Exception {
        var state = state(context, app, mini);
        if (state.getBoolean("target_missing", false)) return;
        if (!state.edit().putBoolean("target_missing", true)
                .putLong("target_missing_at", System.currentTimeMillis()).commit())
            throw new IllegalStateException("STATE");
    }

    static synchronized void clearTargetMissing(Context context, String app, String mini) throws Exception {
        var state = state(context, app, mini);
        if (!state.getBoolean("target_missing", false) && !state.contains("target_missing_at")) return;
        if (!state.edit().remove("target_missing").remove("target_missing_at").commit())
            throw new IllegalStateException("STATE");
    }

    private static String keyPrefix(String app) {
        try { return key(app); } catch (Exception e) { throw new IllegalArgumentException(); }
    }

    static boolean accepted(Context context, String appPackage) throws Exception {
        return accepted(context, appPackage, "");
    }

    static String registrationId(Context context, String appPackage) throws Exception {
        return registrationId(context, appPackage, "");
    }
}
