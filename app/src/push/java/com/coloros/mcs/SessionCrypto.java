package com.coloros.mcs;

import java.security.GeneralSecurityException;
import java.security.PublicKey;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/** Independent public-JCA primitives for local compatibility research, not cloud authentication. */
final class SessionCrypto {
    private SessionCrypto() {}

    static byte[] newAesKey() throws GeneralSecurityException {
        KeyGenerator generator = KeyGenerator.getInstance("AES");
        generator.init(128);
        return generator.generateKey().getEncoded();
    }

    static byte[] encrypt(byte[] key, byte[] iv, byte[] plaintext)
            throws GeneralSecurityException {
        return aes(Cipher.ENCRYPT_MODE, key, iv, plaintext);
    }

    static byte[] decrypt(byte[] key, byte[] iv, byte[] ciphertext)
            throws GeneralSecurityException {
        return aes(Cipher.DECRYPT_MODE, key, iv, ciphertext);
    }

    private static byte[] aes(int mode, byte[] key, byte[] iv, byte[] input)
            throws GeneralSecurityException {
        Cipher cipher = Cipher.getInstance("AES/CBC/PKCS5Padding");
        cipher.init(mode, new SecretKeySpec(key, "AES"), new IvParameterSpec(iv));
        return cipher.doFinal(input);
    }

    static byte[] wrap(PublicKey key, byte[] plaintext) throws GeneralSecurityException {
        Cipher cipher = Cipher.getInstance("RSA/ECB/PKCS1Padding");
        cipher.init(Cipher.ENCRYPT_MODE, key);
        return cipher.doFinal(plaintext);
    }
}
