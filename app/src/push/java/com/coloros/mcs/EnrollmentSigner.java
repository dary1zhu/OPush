package com.coloros.mcs;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Map;
import java.util.TreeMap;

/** Explicit-input protocol experiment. No built-in OEM credential or implicit identity. */
final class EnrollmentSigner {
    private EnrollmentSigner() {}

    static String sign(Map<String, String> fields, String secret) throws GeneralSecurityException {
        if (secret == null || secret.isEmpty()) throw new IllegalArgumentException();
        StringBuilder canonical = new StringBuilder();
        for (Map.Entry<String, String> entry : new TreeMap<>(fields).entrySet()) {
            if (entry.getKey().isEmpty() || entry.getValue() == null || entry.getValue().isEmpty())
                continue;
            canonical.append(entry.getKey()).append('=').append(entry.getValue()).append('&');
        }
        canonical.append(secret);
        byte[] digest = MessageDigest.getInstance("MD5")
                .digest(canonical.toString().getBytes(StandardCharsets.UTF_8));
        char[] hex = "0123456789abcdef".toCharArray();
        StringBuilder result = new StringBuilder(32);
        for (byte value : digest) {
            result.append(hex[(value & 0xff) >>> 4]);
            result.append(hex[value & 15]);
        }
        return result.toString();
    }
}
