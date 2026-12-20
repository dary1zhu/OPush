package com.coloros.mcs;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.Arrays;

/** Synthetic-only comparison against the local sample's explicit-input encoder. */
final class McsConnectContract {
    private static final String MQTT = "com.heytap.push.codec.mqtt.";

    static int verify(ClassLoader loader) throws Exception {
        Class<?> type = loader.loadClass(MQTT + "MqttMessageType");
        Class<?> qos = loader.loadClass(MQTT + "MqttQoS");
        Class<?> fixed = loader.loadClass(MQTT + "MqttFixedHeader");
        Class<?> variable = loader.loadClass(MQTT + "MqttConnectVariableHeader");
        Class<?> payload = loader.loadClass(MQTT + "MqttConnectPayload");
        Constructor<?> fixedConstructor = fixed.getConstructor(type, boolean.class, qos, boolean.class, int.class);
        Object fixedHeader = fixedConstructor.newInstance(type.getField("CONNECT").get(null), false,
                qos.getField("AT_MOST_ONCE").get(null), false, 0);
        Constructor<?> variableConstructor = variable.getConstructor(String.class, int.class,
                boolean.class, boolean.class, boolean.class, boolean.class, boolean.class,
                boolean.class, boolean.class, int.class);
        Constructor<?> payloadConstructor = payload.getConstructor(String.class, String.class,
                String.class, String.class, String.class, String.class, String.class, int.class);
        Constructor<?> messageConstructor = loader.loadClass(MQTT + "MqttConnectMessage")
                .getConstructor(fixed, variable, payload);
        Class<?> allocator = loader.loadClass("io.netty.buffer.ByteBufAllocator");
        Object heapAllocator = loader.loadClass("io.netty.buffer.UnpooledByteBufAllocator")
                .getConstructor(boolean.class).newInstance(false);
        Method encode = loader.loadClass(MQTT + "MqttEncoder").getMethod("doEncode", allocator,
                loader.loadClass(MQTT + "MqttMessage"));
        Class<?> buffer = loader.loadClass("io.netty.buffer.ByteBuf");
        int cases = 0;
        for (int mask = 0; mask < 128; mask++) {
            String[] fields = {"fixture", null, null, null, null, null, null};
            for (int i = 1; i < fields.length; i++) {
                if ((mask & (1 << (i - 1))) != 0) fields[i] = "synthetic-" + i;
            }
            compare(fields, 60, (mask & 64) == 0 ? null : 12345, fixedHeader,
                    variableConstructor, payloadConstructor, messageConstructor,
                    heapAllocator, encode, buffer);
            cases++;
        }
        for (int length : new int[]{0, 1, 115, 116, 16371, 16372, 65535}) {
            char[] chars = new char[length];
            Arrays.fill(chars, 'x');
            compare(new String[]{new String(chars), null, null, null, null, null, null},
                    0, null, fixedHeader, variableConstructor, payloadConstructor,
                    messageConstructor, heapAllocator, encode, buffer);
            cases++;
            compare(new String[]{new String(chars), "", "测试", null, null, "00ff", "😀"},
                    65535, Integer.MIN_VALUE, fixedHeader, variableConstructor,
                    payloadConstructor, messageConstructor, heapAllocator, encode, buffer);
            cases++;
        }
        return cases;
    }

    private static void compare(String[] fields, int keepAlive, Integer maxId, Object fixed,
            Constructor<?> variable, Constructor<?> payload, Constructor<?> message,
            Object allocator, Method encode, Class<?> buffer) throws Exception {
        Object[] headerArgs = new Object[10];
        headerArgs[0] = "MQTT"; headerArgs[1] = 4;
        for (int i = 1; i < fields.length; i++) headerArgs[i + 1] = fields[i] != null;
        headerArgs[8] = maxId != null; headerArgs[9] = keepAlive;
        Object[] payloadArgs = new Object[8];
        for (int i = 0; i < fields.length; i++) payloadArgs[i] = fields[i] == null ? "" : fields[i];
        payloadArgs[7] = maxId == null ? 0 : maxId;
        Object packet = message.newInstance(fixed, variable.newInstance(headerArgs), payload.newInstance(payloadArgs));
        Object encoded = encode.invoke(null, allocator, packet);
        requireBytes(encoded, buffer, McsConnectFrame.encode(keepAlive, fields, maxId));
    }

    static void verifyPacket(ClassLoader loader, Object packet, byte[] expected) throws Exception {
        Class<?> allocator = loader.loadClass("io.netty.buffer.ByteBufAllocator");
        Object heap = loader.loadClass("io.netty.buffer.UnpooledByteBufAllocator")
                .getConstructor(boolean.class).newInstance(false);
        Object encoded = loader.loadClass(MQTT + "MqttEncoder")
                .getMethod("doEncode", allocator, loader.loadClass(MQTT + "MqttMessage"))
                .invoke(null, heap, packet);
        requireBytes(encoded, loader.loadClass("io.netty.buffer.ByteBuf"), expected);
    }

    static void verifyFields(ClassLoader loader, String[] fields, int keepAlive, Integer maxId) throws Exception {
        Class<?> type = loader.loadClass(MQTT + "MqttMessageType");
        Class<?> qos = loader.loadClass(MQTT + "MqttQoS");
        Class<?> fixed = loader.loadClass(MQTT + "MqttFixedHeader");
        Class<?> variable = loader.loadClass(MQTT + "MqttConnectVariableHeader");
        Class<?> payload = loader.loadClass(MQTT + "MqttConnectPayload");
        Object fixedHeader = fixed.getConstructor(type, boolean.class, qos, boolean.class, int.class)
                .newInstance(type.getField("CONNECT").get(null), false, qos.getField("AT_MOST_ONCE").get(null), false, 0);
        compare(fields, keepAlive, maxId, fixedHeader, variable.getConstructor(String.class, int.class,
                boolean.class, boolean.class, boolean.class, boolean.class, boolean.class,
                boolean.class, boolean.class, int.class), payload.getConstructor(String.class, String.class,
                String.class, String.class, String.class, String.class, String.class, int.class),
                loader.loadClass(MQTT + "MqttConnectMessage").getConstructor(fixed, variable, payload),
                loader.loadClass("io.netty.buffer.UnpooledByteBufAllocator").getConstructor(boolean.class).newInstance(false),
                loader.loadClass(MQTT + "MqttEncoder").getMethod("doEncode",
                        loader.loadClass("io.netty.buffer.ByteBufAllocator"), loader.loadClass(MQTT + "MqttMessage")),
                loader.loadClass("io.netty.buffer.ByteBuf"));
    }

    private static void requireBytes(Object encoded, Class<?> buffer, byte[] expected) throws Exception {
        byte[] bytes = null;
        try {
            int size = (Integer) buffer.getMethod("readableBytes").invoke(encoded);
            if (size < 0 || size > 512 * 1024) throw new IllegalStateException();
            bytes = new byte[size];
            buffer.getMethod("readBytes", byte[].class).invoke(encoded, (Object) bytes);
            if (!Arrays.equals(bytes, expected)) throw new IllegalStateException();
        } finally {
            if (bytes != null) Arrays.fill(bytes, (byte) 0);
            buffer.getMethod("release").invoke(encoded);
        }
    }
}
