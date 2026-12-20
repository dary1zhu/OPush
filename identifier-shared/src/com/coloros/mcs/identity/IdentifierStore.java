package com.coloros.mcs.identity;

import android.content.Context;
import android.content.pm.PackageManager;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/** Locally generated compatibility IDs, never firmware/device identifiers or credentials. */
public final class IdentifierStore {
    private static final String STATE = "compatibility_identifiers";
    private static synchronized String seed(Context context) {
        var state = context.getSharedPreferences(STATE, Context.MODE_PRIVATE);
        String seed = state.getString("seed", "");
        if (seed.isEmpty()) {
            seed = UUID.randomUUID().toString();
            if (!state.edit().putString("seed", seed).commit()) throw new IllegalStateException("Identifier storage unavailable");
        }
        return seed;
    }

    public static synchronized void reset(Context context) {
        if (!context.getSharedPreferences(STATE, Context.MODE_PRIVATE).edit()
                .putString("seed", UUID.randomUUID().toString()).commit())
            throw new IllegalStateException("Identifier reset unavailable");
    }

    public static String get(Context context, int uid, String pkg, String sign, String type) {
        IdentifierProtocol.requireCaller(context, uid, pkg);
        if (!java.util.Set.of("OUID", "OAID", "AUID", "AAID", "DUID", "VAID").contains(type)) return "";
        try {
            var info = context.getPackageManager().getPackageInfo(pkg, PackageManager.GET_SIGNATURES);
            if (info.signatures == null || info.signatures.length == 0) return "";
            byte[] certificate = info.signatures[0].toByteArray();
            String sha1 = hex(MessageDigest.getInstance("SHA-1").digest(certificate));
            String sha256 = hex(MessageDigest.getInstance("SHA-256").digest(certificate));
            if (!sign.isEmpty() && !sha1.equalsIgnoreCase(sign) && !sha256.equalsIgnoreCase(sign))
                throw new SecurityException("Identifier signature mismatch");
            String scope = switch (type) {
                case "OUID", "OAID" -> "OAID";
                case "DUID", "VAID" -> "VAID|" + sha256;
                default -> "AAID|" + pkg + "|" + sha256;
            };
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(seed(context).getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return hex(mac.doFinal(scope.getBytes(StandardCharsets.UTF_8))).substring(0, 32);
        } catch (SecurityException failure) { throw failure; }
        catch (Exception unavailable) { return ""; }
    }

    private static String hex(byte[] bytes) {
        StringBuilder result = new StringBuilder();
        for (byte value : bytes) result.append(String.format(java.util.Locale.ROOT, "%02x", value & 255));
        return result.toString();
    }
}
