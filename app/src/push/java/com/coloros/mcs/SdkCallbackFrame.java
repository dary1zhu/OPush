package com.coloros.mcs;

import java.security.GeneralSecurityException;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/** Explicit-input SDK AES envelope compatibility; this format does not authenticate its sender. */
final class SdkCallbackFrame {
    private static final String SEPARATOR = "%IV1%";

    private SdkCallbackFrame() {}

    static String encrypt(byte[] key, byte[] plaintext) throws GeneralSecurityException {
        if (plaintext.length > 512 * 1024) throw new IllegalArgumentException();
        Cipher cipher = Cipher.getInstance("AES/CTR/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"));
        return Base64.getEncoder().encodeToString(cipher.doFinal(plaintext)) + SEPARATOR
                + Base64.getEncoder().encodeToString(cipher.getIV());
    }

    static byte[] decrypt(byte[] key, String envelope) throws GeneralSecurityException {
        if (envelope.length() > 1024 * 1024) throw new IllegalArgumentException();
        int split = envelope.indexOf(SEPARATOR);
        if (split < 0 || split != envelope.lastIndexOf(SEPARATOR)) throw new IllegalArgumentException();
        byte[] ciphertext = Base64.getDecoder().decode(envelope.substring(0, split));
        byte[] iv = Base64.getDecoder().decode(envelope.substring(split + SEPARATOR.length()));
        if (iv.length != 16) throw new IllegalArgumentException();
        Cipher cipher = Cipher.getInstance("AES/CTR/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new IvParameterSpec(iv));
        return cipher.doFinal(ciphertext);
    }
}
