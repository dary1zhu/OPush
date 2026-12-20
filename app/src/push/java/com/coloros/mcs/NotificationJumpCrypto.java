package com.coloros.mcs;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/** SDK-compatible AES envelope for messageJumpContent. */
final class NotificationJumpCrypto {
    private NotificationJumpCrypto() {}

    static String encrypt(String value, byte[] key) throws Exception {
        if (value == null || value.isEmpty() || key == null || key.length != 16)
            throw new IllegalArgumentException("NOTIFICATION_JUMP_KEY");
        byte[] plain = value.getBytes(StandardCharsets.UTF_8);
        byte[] encrypted = null;
        try {
            Cipher cipher = Cipher.getInstance("AES/CBC/PKCS5Padding");
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new IvParameterSpec(new byte[16]));
            encrypted = cipher.doFinal(plain);
            return hex(encrypted);
        } finally {
            Arrays.fill(plain, (byte) 0);
            if (encrypted != null) Arrays.fill(encrypted, (byte) 0);
        }
    }

    private static String hex(byte[] value) {
        char[] out = new char[value.length * 2];
        char[] digits = "0123456789ABCDEF".toCharArray();
        for (int i = 0; i < value.length; i++) {
            int octet = value[i] & 255;
            out[i * 2] = digits[octet >>> 4];
            out[i * 2 + 1] = digits[octet & 15];
        }
        return new String(out);
    }
}
