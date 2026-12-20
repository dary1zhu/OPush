package com.coloros.mcs;

import java.io.ByteArrayInputStream;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.net.ProtocolException;

/** Synthetic control headers and refusal codes only; no runtime or cloud state. */
final class McsSessionContract {
    private static final String MQTT = "com.heytap.push.codec.mqtt.";

    static int verifyMaterial(ClassLoader loader) throws Exception {
        byte[] key = SessionCrypto.newAesKey();
        try {
            var generator = java.security.KeyPairGenerator.getInstance("RSA");
            generator.initialize(1024);
            var pair = generator.generateKeyPair();
            byte[] metadata = new byte[256];
            for (int i = 0; i < metadata.length; i++) metadata[i] = (byte) i;
            String[] input = {"synthetic-own-device", null, null, "synthetic-provider-key",
                    "synthetic-provider-secret", null, McsSessionMaterial.hex(metadata, false)};
            String[] fields = McsSessionMaterial.fields(key, pair.getPublic(), input[0], input[3], input[4], metadata);
            var encrypt = loader.loadClass("com.heytap.mcs.cipher.AESUtil")
                    .getMethod("encrypt", byte[].class, byte[].class, byte[].class);
            int cases = 0;
            for (int i : new int[]{0, 3, 4, 6}) {
                byte[] encrypted = (byte[]) encrypt.invoke(null, key, key,
                        input[i].getBytes(java.nio.charset.StandardCharsets.UTF_8));
                if (!fields[i].equals(McsSessionMaterial.hex(encrypted, true))) throw new IllegalStateException();
                cases++;
            }
            if (!input[6].equals(loader.loadClass("xd.e").getMethod("a", byte[].class)
                    .invoke(null, (Object) metadata))) throw new IllegalStateException();
            cases++;
            byte[] wrapped = (byte[]) loader.loadClass("com.heytap.mcs.cipher.RSAUtil")
                    .getMethod("encrypt", String.class, byte[].class).invoke(null,
                            java.util.Base64.getEncoder().encodeToString(pair.getPublic().getEncoded()), key);
            var unwrap = javax.crypto.Cipher.getInstance("RSA/ECB/PKCS1Padding");
            unwrap.init(javax.crypto.Cipher.DECRYPT_MODE, pair.getPrivate());
            if (!java.util.Arrays.equals(key, unwrap.doFinal(wrapped))) throw new IllegalStateException();
            cases++;
            byte[] ownWrapped = new byte[fields[5].length() / 2];
            for (int i = 0; i < ownWrapped.length; i++)
                ownWrapped[i] = (byte) Integer.parseInt(fields[5].substring(2 * i, 2 * i + 2), 16);
            if (!java.util.Arrays.equals(key, unwrap.doFinal(ownWrapped))) throw new IllegalStateException();
            cases++;
            if (!fields[5].matches("[0-9A-F]{256}")) throw new IllegalStateException();
            cases++;
            McsConnectContract.verifyFields(loader, fields, 600, 0);
            return cases + 1;
        } finally { java.util.Arrays.fill(key, (byte) 0); }
    }

    static int verify(ClassLoader loader) throws Exception {
        Class<?> buffer = loader.loadClass("io.netty.buffer.ByteBuf");
        Object allocator = loader.loadClass("io.netty.buffer.UnpooledByteBufAllocator")
                .getConstructor(boolean.class).newInstance(false);
        Method allocate = loader.loadClass("io.netty.buffer.ByteBufAllocator").getMethod("heapBuffer", int.class);
        Method decode = loader.loadClass(MQTT + "MqttDecoder").getDeclaredMethod("decodeFixedHeader", buffer);
        decode.setAccessible(true);
        Method type = loader.loadClass(MQTT + "MqttFixedHeader").getMethod("messageType");
        Method codeOf = loader.loadClass(MQTT + "MqttConnectReturnCode").getMethod("valueOf", byte.class);
        Method decodeAck = loader.loadClass(MQTT + "MqttDecoder")
                .getDeclaredMethod("decodeConnAckVariableHeader", buffer);
        decodeAck.setAccessible(true);
        var resultValue = loader.loadClass(MQTT + "Result").getDeclaredField("value");
        resultValue.setAccessible(true);
        Method returnCode = loader.loadClass(MQTT + "MqttConnAckVariableHeader").getMethod("connectReturnCode");
        Method byteValue = loader.loadClass(MQTT + "MqttConnectReturnCode").getMethod("byteValue");
        int cases = 0;
        for (int value = 0; value < 256; value++) {
            for (boolean ping : new boolean[]{false, true}) {
                byte[] header = {(byte) value, (byte) (ping ? 0 : 2)};
                Object bytes = allocate.invoke(allocator, 2);
                boolean original = false;
                try {
                    buffer.getMethod("writeBytes", byte[].class).invoke(bytes, (Object) header);
                    try {
                        Enum<?> decodedType = (Enum<?>) type.invoke(decode.invoke(null, bytes));
                        original = (ping ? "PINGRESP" : "CONNACK").equals(decodedType.name());
                    } catch (InvocationTargetException e) {
                        String failure = e.getCause().getClass().getName();
                        if (!(e.getCause() instanceof IllegalArgumentException)
                                && !"io.netty.handler.codec.DecoderException".equals(failure)) throw e;
                    }
                } finally { buffer.getMethod("release").invoke(bytes); }
                boolean independent = true;
                try {
                    if (ping) McsSessionResponse.pingResponse(new ByteArrayInputStream(header));
                    else McsSessionResponse.connAck(new ByteArrayInputStream(new byte[]{(byte) value, 2, 0, 0}));
                } catch (ProtocolException e) { independent = false; }
                if (original != independent) throw new IllegalStateException();
                cases++;
            }
            boolean original = true, independent = true;
            try { codeOf.invoke(null, (byte) value); }
            catch (InvocationTargetException e) {
                if (!(e.getCause() instanceof IllegalArgumentException)) throw e;
                original = false;
            }
            try { McsSessionResponse.connAck(new ByteArrayInputStream(new byte[]{0x20, 2, 0, (byte) value})); }
            catch (ProtocolException e) { independent = false; }
            if (original != independent) throw new IllegalStateException();
            cases++;
            for (int code : new int[]{0, 1, 2, 3, 4, 5, 101, 102, 103}) {
                Object bytes = allocate.invoke(allocator, 2);
                try {
                    buffer.getMethod("writeBytes", byte[].class).invoke(bytes,
                            (Object) new byte[]{(byte) value, (byte) code});
                    Object variable = resultValue.get(decodeAck.invoke(null, bytes));
                    int decodedCode = (Byte) byteValue.invoke(returnCode.invoke(variable));
                    int independentCode = McsSessionResponse.connAck(new ByteArrayInputStream(
                            new byte[]{0x20, 2, (byte) value, (byte) code}));
                    if (decodedCode != independentCode) throw new IllegalStateException();
                } finally { buffer.getMethod("release").invoke(bytes); }
                cases++;
            }
        }
        Class<?> factory = loader.loadClass("xd.e");
        McsConnectContract.verifyPacket(loader, factory.getMethod("g").invoke(null),
                new byte[]{(byte) 0xc0, 0});
        McsConnectContract.verifyPacket(loader, factory.getMethod("h").invoke(null),
                new byte[]{(byte) 0xd0, 0});
        return cases + 2;
    }
}
