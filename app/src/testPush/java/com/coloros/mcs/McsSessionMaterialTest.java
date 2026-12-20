package com.coloros.mcs;

import static org.junit.Assert.*;
import java.nio.charset.StandardCharsets;
import java.security.KeyPairGenerator;
import java.util.HexFormat;
import javax.crypto.Cipher;
import org.junit.Test;

public class McsSessionMaterialTest {
    @Test public void protocolKeysAreFreshSixteenBytePrintableAscii() {
        byte[] first = McsSessionMaterial.newProtocolKey(), second = McsSessionMaterial.newProtocolKey();
        assertEquals(16, first.length);
        assertEquals(16, second.length);
        assertFalse(java.util.Arrays.equals(first, second));
        for (byte[] key : new byte[][]{first, second})
            for (byte value : key) assertTrue(value >= 33 && value <= 126);
    }

    @Test public void explicitInputsRoundTripWithoutNativeOrEmbeddedCredentials() throws Exception {
        var generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(1024);
        var pair = generator.generateKeyPair();
        byte[] key = SessionCrypto.newAesKey(), before = key.clone();
        byte[] metadata = {0x0a, 3, 'C', 'N', 'x'};
        String[] fields = McsSessionMaterial.fields(key, pair.getPublic(), "synthetic-own-device",
                "synthetic-provider-key", "synthetic-provider-secret", metadata);
        assertNull(fields[1]); assertNull(fields[2]);
        assertEquals(256, fields[5].length());
        Cipher unwrap = Cipher.getInstance("RSA/ECB/PKCS1Padding");
        unwrap.init(Cipher.DECRYPT_MODE, pair.getPrivate());
        assertArrayEquals(key, unwrap.doFinal(HexFormat.of().parseHex(fields[5])));
        String[] expected = {"synthetic-own-device", null, null, "synthetic-provider-key",
                "synthetic-provider-secret", null, "0a03434e78"};
        for (int i : new int[]{0, 3, 4, 6}) {
            assertTrue(fields[i].matches("(?:[0-9A-F]{32})+"));
            assertEquals(expected[i], new String(SessionCrypto.decrypt(key, key,
                    HexFormat.of().parseHex(fields[i])), StandardCharsets.UTF_8));
        }
        assertArrayEquals(before, key);
        assertArrayEquals(new byte[]{0x0a, 3, 'C', 'N', 'x'}, metadata);
        String[] second = McsSessionMaterial.fields(key, pair.getPublic(), "synthetic-own-device",
                "synthetic-provider-key", "synthetic-provider-secret", metadata);
        assertNotEquals(fields[5], second[5]); // PKCS#1 wrapping must remain randomized.
        assertNotNull(McsConnectFrame.encode(600, fields, 0));
    }

    @Test public void rejectsMissingInputsInsteadOfProducingNativeErrorSentinels() throws Exception {
        var generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(1024);
        var pub = generator.generateKeyPair().getPublic();
        byte[] key = new byte[16], metadata = {1};
        assertThrows(IllegalArgumentException.class, () -> McsSessionMaterial.fields(
                new byte[5], pub, "own", "key", "secret", metadata));
        assertThrows(IllegalArgumentException.class, () -> McsSessionMaterial.fields(
                key, pub, "", "key", "secret", metadata));
        assertThrows(IllegalArgumentException.class, () -> McsSessionMaterial.fields(
                key, pub, "own", "", "secret", metadata));
        assertThrows(IllegalArgumentException.class, () -> McsSessionMaterial.fields(
                key, pub, "own", "key", "", metadata));
        assertThrows(IllegalArgumentException.class, () -> McsSessionMaterial.fields(
                key, pub, "own", "key", "secret", new byte[0]));
        assertThrows(IllegalArgumentException.class, () -> McsSessionMaterial.fields(
                key, pub, "own", "key", "secret", new byte[16385]));
        assertNotNull(McsConnectFrame.encode(600, McsSessionMaterial.fields(
                key, pub, "own", "key", "secret", new byte[16000]), 0));
        assertThrows(IllegalArgumentException.class, () -> McsSessionMaterial.fields(
                key, pub, "\ud800", "key", "secret", metadata));
    }
}
