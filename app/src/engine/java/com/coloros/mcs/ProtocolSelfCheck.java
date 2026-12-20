package com.coloros.mcs;

import java.util.Arrays;

/** Production smoke check for the owned codecs; exhaustive contract comparison is test-only. */
final class ProtocolSelfCheck {
    static final int VERSION = 1;
    static void verify() throws Exception {
        byte[] key = "0123456789ABCDEF".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        byte[] plain = "synthetic-protocol".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        byte[] encrypted = SessionCrypto.encrypt(key, key, plain);
        byte[] decoded = SessionCrypto.decrypt(key, key, encrypted);
        try {
            if (!Arrays.equals(plain, decoded)) throw new IllegalStateException("SESSION_CRYPTO_CHECK");
            if (McsSessionResponse.connAck(new java.io.ByteArrayInputStream(new byte[]{0x20, 2, 0, 0})) != 0)
                throw new IllegalStateException("CONNACK_CHECK");
            if (!Arrays.equals(ConnectionMetadata.encode(java.util.Map.of(2, "CN"), true, 0, 0),
                    new byte[]{0x12, 2, 'C', 'N', 0x50, 1, (byte) 0x98, 1, 0, (byte) 0xa8, 1, 0}))
                throw new IllegalStateException("METADATA_CHECK");
        } finally { Arrays.fill(key, (byte) 0); Arrays.fill(encrypted, (byte) 0); Arrays.fill(decoded, (byte) 0); }
    }
}
