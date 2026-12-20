package com.coloros.mcs;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import java.util.Arrays;
import org.junit.Test;

public class SessionCryptoTest {
    @Test public void matchesNistSp80038aCbcFirstBlockWithPkcsPadding() throws Exception {
        byte[] key = hex("2b7e151628aed2a6abf7158809cf4f3c");
        byte[] iv = hex("000102030405060708090a0b0c0d0e0f");
        byte[] plain = hex("6bc1bee22e409f96e93d7e117393172a");
        byte[] cipher = SessionCrypto.encrypt(key, iv, plain);
        assertEquals(32, cipher.length);
        assertArrayEquals(hex("7649abac8119b246cee98e9b12e9197d"), Arrays.copyOf(cipher, 16));
        assertArrayEquals(plain, SessionCrypto.decrypt(key, iv, cipher));
    }

    private static byte[] hex(String value) {
        byte[] bytes = new byte[value.length() / 2];
        for (int i = 0; i < bytes.length; i++)
            bytes[i] = (byte) Integer.parseInt(value.substring(i * 2, i * 2 + 2), 16);
        return bytes;
    }
}
