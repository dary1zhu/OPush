package com.coloros.mcs;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.PublicKey;
import java.util.Arrays;

/** Explicit caller-owned session inputs only. No native calls or embedded provider credentials. */
final class McsSessionMaterial {
    static byte[] newProtocolKey() {
        byte[] key = new byte[16];
        var random = new java.security.SecureRandom();
        // Keep the fixed sample's printable-ASCII key shape without copying its alphabet or PRNG.
        for (int i = 0; i < key.length; i++) key[i] = (byte) (33 + random.nextInt(94));
        return key;
    }

    static String[] fields(byte[] key, PublicKey wrappingKey, String ownDeviceId,
            String providerKey, String providerSecret, byte[] metadata) throws GeneralSecurityException {
        if (key == null || key.length != 16 || wrappingKey == null || ownDeviceId == null
                || ownDeviceId.isEmpty() || providerKey == null || providerKey.isEmpty()
                || providerSecret == null || providerSecret.isEmpty() || metadata == null
                || metadata.length == 0 || metadata.length > 16000) throw new IllegalArgumentException();
        return new String[]{encrypt(key, ownDeviceId), null, null, encrypt(key, providerKey),
                encrypt(key, providerSecret), hex(SessionCrypto.wrap(wrappingKey, key), true),
                encrypt(key, hex(metadata, false))};
    }

    static String encrypt(byte[] key, String input) throws GeneralSecurityException {
        if (input == null || !StandardCharsets.UTF_8.newEncoder().canEncode(input))
            throw new IllegalArgumentException();
        byte[] plaintext = input.getBytes(StandardCharsets.UTF_8);
        try {
            if (plaintext.length > 32751) throw new IllegalArgumentException();
            // Fixed-sample protocol uses the session key as its IV.
            return hex(SessionCrypto.encrypt(key, key, plaintext), true);
        } finally { Arrays.fill(plaintext, (byte) 0); }
    }

    static String hex(byte[] bytes, boolean uppercase) {
        char[] digits = (uppercase ? "0123456789ABCDEF" : "0123456789abcdef").toCharArray();
        char[] output = new char[bytes.length * 2];
        for (int i = 0; i < bytes.length; i++) {
            output[2 * i] = digits[(bytes[i] & 255) >>> 4];
            output[2 * i + 1] = digits[bytes[i] & 15];
        }
        return new String(output);
    }
}
