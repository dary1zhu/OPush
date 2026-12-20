package com.coloros.mcs;

import android.content.Context;
import android.content.pm.PackageManager;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.DESKeySpec;

/** SDK-wide interoperability constants, authorized separately from native provider credentials. */
final class SdkCallbackCrypto {
    private static final String SDK_AES = "isvrbeT7qUywVEZ1Ia0/aUVA/TcFaeV0wC8qFLc8rg4=";

    static boolean usesAes(Context context, String target) throws PackageManager.NameNotFoundException {
        var metadata = context.getPackageManager().getApplicationInfo(target, PackageManager.GET_META_DATA).metaData;
        return metadata != null && metadata.getInt("sdkVersion", 0) >= 2210;
    }
    // Legacy SDK callback format is fixed on the wire; only older SDK clients use DES/ECB.
    @android.annotation.SuppressLint("GetInstance")
    static String encrypt(String value, boolean aes) throws Exception {
        if (value == null || (!aes && value.isEmpty())) return "";
        if (!StandardCharsets.UTF_8.newEncoder().canEncode(value) || value.length() > 65536) throw new IllegalArgumentException();
        byte[] input = value.getBytes(StandardCharsets.UTF_8);
        try {
            if (aes) {
                byte[] key = Base64.getDecoder().decode(SDK_AES);
                try { return SdkCallbackFrame.encrypt(key, input); }
                finally { Arrays.fill(key, (byte) 0); }
            }
            // The legacy SDK derives its protocol key from this public package identifier.
            byte[] name = "com.nearme.mcs".getBytes(StandardCharsets.UTF_8);
            for (int i = 0; i + 1 < name.length; i += 2) {
                byte swap = name[i]; name[i] = name[i + 1]; name[i + 1] = swap;
            }
            byte[] key = Base64.getMimeDecoder().decode(name);
            try {
                Cipher cipher = Cipher.getInstance("DES/ECB/PKCS5Padding");
                cipher.init(Cipher.ENCRYPT_MODE, SecretKeyFactory.getInstance("DES").generateSecret(new DESKeySpec(key)));
                return android.util.Base64.encodeToString(cipher.doFinal(input), android.util.Base64.DEFAULT).trim();
            } finally { Arrays.fill(key, (byte) 0); Arrays.fill(name, (byte) 0); }
        } finally { Arrays.fill(input, (byte) 0); }
    }
}
