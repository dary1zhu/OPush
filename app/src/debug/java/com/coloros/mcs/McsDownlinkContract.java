package com.coloros.mcs;

import java.io.ByteArrayInputStream;
import java.lang.reflect.InvocationTargetException;
import java.net.ProtocolException;
import java.util.Arrays;

/** Synthetic explicit-input comparisons only; no enrollment, credentials or messages. */
final class McsDownlinkContract {
    private static final String MQTT = "com.heytap.push.codec.mqtt.";

    static int verify(ClassLoader loader) throws Exception {
        Class<?> buffer = loader.loadClass("io.netty.buffer.ByteBuf");
        Object allocator = loader.loadClass("io.netty.buffer.UnpooledByteBufAllocator")
                .getConstructor(boolean.class).newInstance(false);
        var allocate = loader.loadClass("io.netty.buffer.ByteBufAllocator").getMethod("heapBuffer", int.class);
        var decode = loader.loadClass(MQTT + "MqttDecoder").getDeclaredMethod("decodeFixedHeader", buffer);
        decode.setAccessible(true);
        var type = loader.loadClass(MQTT + "MqttFixedHeader").getMethod("messageType");
        int cases = 0;
        for (int value = 0; value < 256; value++) {
            Object bytes = allocate.invoke(allocator, 2);
            boolean original = false;
            try {
                buffer.getMethod("writeBytes", byte[].class).invoke(bytes, (Object) new byte[]{(byte) value, 4});
                try {
                    original = "PUBLISH".equals(((Enum<?>) type.invoke(decode.invoke(null, bytes))).name());
                } catch (InvocationTargetException e) {
                    if (!(e.getCause() instanceof IllegalArgumentException)
                            && !"io.netty.handler.codec.DecoderException".equals(e.getCause().getClass().getName()))
                        throw e;
                }
            } finally { buffer.getMethod("release").invoke(bytes); }
            boolean independent = true;
            try (var ignored = McsDownlinkCodec.readPublish(new ByteArrayInputStream(
                    new byte[]{(byte) value, 4, 0, 1, 0, 2}), 0)) {
                // Header comparison only.
            } catch (ProtocolException e) { independent = false; }
            if (original != independent) throw new IllegalStateException("PUBLISH_HEADER_MISMATCH_" + value);
            cases++;
        }
        var factory = loader.loadClass("xd.e");
        var encode = loader.loadClass(MQTT + "MqttEncoder").getMethod("doEncode",
                loader.loadClass("io.netty.buffer.ByteBufAllocator"), loader.loadClass(MQTT + "MqttMessage"));
        var ack = factory.getMethod("i", int.class, short.class);
        for (int channel : new int[]{0, 1, 32767, 32768, 65535}) {
            for (int id : new int[]{0, 1, -1, 32768, 65535, Integer.MIN_VALUE, Integer.MAX_VALUE}) {
                Object packet = null;
                boolean original = true, independent = true;
                try { packet = ack.invoke(null, id, (short) channel); }
                catch (InvocationTargetException e) {
                    if (!(e.getCause() instanceof IllegalArgumentException)) throw e;
                    original = false;
                }
                byte[] expected = null;
                try { expected = McsDownlinkCodec.pubAck(channel, id); }
                catch (IllegalArgumentException e) { independent = false; }
                if (original != independent)
                    throw new IllegalStateException("ACK_ID_BOUNDARY_MISMATCH_" + channel + "_" + id);
                if (original) McsConnectContract.verifyPacket(loader, packet, expected);
                cases++;
            }
            for (int messageType : new int[]{0, 1, 32767, 32768, 65535}) {
                for (int length : new int[]{0, 1, 123, 124, 16379, 16380}) {
                    byte[] payload = new byte[length];
                    Arrays.fill(payload, (byte) 0x5a);
                    Object packet = factory.getMethod("j", byte[].class, short.class, short.class)
                            .invoke(null, payload, (short) channel, (short) messageType);
                    Object encoded = null;
                    try {
                        encoded = encode.invoke(null, allocator, packet);
                        int size = (Integer) buffer.getMethod("readableBytes").invoke(encoded);
                        byte[] wire = new byte[size];
                        buffer.getMethod("readBytes", byte[].class).invoke(encoded, (Object) wire);
                        var input = new ByteArrayInputStream(wire);
                        try (var parsed = McsDownlinkCodec.readPublish(input, 16380)) {
                            if (input.available() != 0 || parsed.header != 0x33 || parsed.channelId != channel
                                    || parsed.messageType != messageType || !Arrays.equals(payload, parsed.payload))
                                throw new IllegalStateException("PUBLISH_FIELDS_MISMATCH_" + parsed.header
                                        + "_" + channel + "_" + parsed.channelId + "_" + messageType
                                        + "_" + parsed.messageType + "_" + length + "_" + parsed.payload.length);
                        }
                    } finally {
                        if (encoded != null) buffer.getMethod("release").invoke(encoded);
                        packet.getClass().getMethod("release").invoke(packet);
                    }
                    cases++;
                }
            }
        }
        return cases; // 256 fixed headers + 35 ACK frames + 150 PUBLISH frames.
    }

    static String schema(ClassLoader loader) throws Exception {
        var result = new org.json.JSONObject();
        for (String model : new String[]{"IPushMessageList", "IPushMessage", "DataMessage"}) {
            Class<?> type = loader.loadClass("com.heytap.push.proto.PushProto$" + model);
            var description = new org.json.JSONObject();
            var fields = new org.json.JSONObject();
            for (var field : type.getDeclaredFields()) {
                if (java.lang.reflect.Modifier.isStatic(field.getModifiers()) && field.getType() == int.class
                        && field.getName().endsWith("_FIELD_NUMBER"))
                    fields.put(field.getName(), field.getInt(null));
            }
            var accessors = new org.json.JSONObject();
            for (var method : type.getDeclaredMethods()) {
                if (method.getName().startsWith("get") && method.getParameterCount() == 0
                        && !java.lang.reflect.Modifier.isStatic(method.getModifiers()))
                    accessors.put(method.getName(), method.getReturnType().getName());
            }
            description.put("field_numbers", fields);
            description.put("getter_types", accessors);
            result.put(model, description);
        }
        return result.toString();
    }
}
