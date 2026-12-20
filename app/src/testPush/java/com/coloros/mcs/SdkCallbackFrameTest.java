package com.coloros.mcs;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertThrows;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.HexFormat;
import org.junit.Test;

public class SdkCallbackFrameTest {
    @Test public void decryptsNistCtrVector() throws Exception {
        byte[] key = HexFormat.of().parseHex("2b7e151628aed2a6abf7158809cf4f3c");
        String frame = Base64.getEncoder().encodeToString(HexFormat.of().parseHex("874d6191b620e3261bef6864990db6ce"))
                + "%IV1%" + Base64.getEncoder().encodeToString(HexFormat.of().parseHex("f0f1f2f3f4f5f6f7f8f9fafbfcfdfeff"));
        assertArrayEquals(HexFormat.of().parseHex("6bc1bee22e409f96e93d7e117393172a"), SdkCallbackFrame.decrypt(key, frame));
    }

    @Test public void usesFreshIvAndPreservesUtf8() throws Exception {
        byte[] key = new byte[16];
        byte[] plaintext = "测试😀".getBytes(StandardCharsets.UTF_8);
        String first = SdkCallbackFrame.encrypt(key, plaintext);
        String second = SdkCallbackFrame.encrypt(key, plaintext);
        assertNotEquals(first, second);
        assertArrayEquals(plaintext, SdkCallbackFrame.decrypt(key, first));
        assertArrayEquals(new byte[0], SdkCallbackFrame.decrypt(key, SdkCallbackFrame.encrypt(key, new byte[0])));
    }

    @Test public void rejectsMalformedAndOversizedEnvelopes() {
        byte[] key = new byte[16];
        for (String value : new String[]{"", "%IV1%", "!%IV1%AAAA", "AAAA%IV1%AAAA%IV1%AAAA", "x".repeat(1024 * 1024 + 1)}) {
            assertThrows(IllegalArgumentException.class, () -> SdkCallbackFrame.decrypt(key, value));
        }
        assertThrows(IllegalArgumentException.class, () -> SdkCallbackFrame.encrypt(key, new byte[512 * 1024 + 1]));
    }
}
