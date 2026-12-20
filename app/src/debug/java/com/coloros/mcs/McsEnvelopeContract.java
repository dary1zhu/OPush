package com.coloros.mcs;

import java.util.Arrays;

/** OEM generated protobuf and JCA comparisons use synthetic values exclusively. */
final class McsEnvelopeContract {
    private static final String PROTO = "com.heytap.push.proto.PushProto$";

    static int verify(ClassLoader loader) throws Exception {
        Class<?> pushType = loader.loadClass(PROTO + "PushMessage");
        Class<?> itemType = loader.loadClass(PROTO + "IPushMessage");
        Class<?> byteString = loader.loadClass("com.oplus.protobuf.ByteString");
        int cases = 0;
        for (int sequence : new int[]{0, 1, 127, 128, 16384, Integer.MAX_VALUE}) {
            for (int length : new int[]{0, 1, 127, 128, 1024}) {
                byte[] content = new byte[length];
                for (int i = 0; i < length; i++) content[i] = (byte) i;
                var push = builder(loader, "PushMessage");
                set(push, "setMessageSequenceNo", int.class, sequence);
                set(push, "setMessageId", String.class, "synthetic-business-id");
                set(push, "setTaskId", String.class, "synthetic-task");
                set(push, "setMessageType", String.class, "synthetic-type");
                set(push, "setMessageContent", byteString,
                        byteString.getMethod("copyFrom", byte[].class).invoke(null, (Object) content));
                var item = builder(loader, "IPushMessage");
                set(item, "setPushMessage", pushType, build(push));
                var list = builder(loader, "IPushMessageList");
                set(list, "addPushMessage", itemType, build(item));
                Object message = build(list);
                byte[] wire = (byte[]) message.getClass().getMethod("toByteArray").invoke(message);
                try (var decoded = McsPushEnvelope.decode(wire)) {
                    var value = decoded.messages.get(0);
                    if (decoded.messages.size() != 1 || !value.hasSequence || value.sequence != sequence
                            || !value.messageId.equals("synthetic-business-id")
                            || !value.taskId.equals("synthetic-task") || !value.type.equals("synthetic-type")
                            || !Arrays.equals(content, value.content)) throw mismatch(cases);
                } finally { Arrays.fill(wire, (byte) 0); }
                cases++;
            }
        }
        for (int length : new int[]{0, 1, 127, 128, 1024}) {
            String text = "合成-data-".repeat(length);
            var builder = builder(loader, "DataMessage");
            set(builder, "setAppPackageName", String.class, "example.synthetic");
            set(builder, "setAppId", String.class, "synthetic-app");
            set(builder, "setContent", String.class, text);
            set(builder, "setDescription", String.class, "synthetic-description");
            set(builder, "setVerifyRegistrationId", boolean.class, true);
            set(builder, "setRegistrationId", String.class, "synthetic-registration");
            set(builder, "setMessageType", int.class, 7);
            Object message = build(builder);
            byte[] wire = (byte[]) message.getClass().getMethod("toByteArray").invoke(message);
            try (var data = McsDataMessage.decode(wire)) {
                if (!data.appPackage.equals("example.synthetic") || !data.appId.equals("synthetic-app")
                        || !data.verifyRegistrationId || !data.registrationId.equals("synthetic-registration")
                        || data.messageType != 7 || !Arrays.equals(data.content,
                        text.getBytes(java.nio.charset.StandardCharsets.UTF_8))) throw mismatch(cases);
            } finally { Arrays.fill(wire, (byte) 0); }
            cases++;
        }
        for (int length : new int[]{0, 1, 127, 128, 1024}) {
            String title = "合成".repeat(length);
            var notification = builder(loader, "NotificationMessage");
            set(notification, "setAppPackageName", String.class, "example.synthetic");
            set(notification, "setAppId", String.class, "synthetic-app");
            set(notification, "setTitle", String.class, title);
            set(notification, "setContent", String.class, "synthetic-content");
            set(notification, "setPriority", String.class, "");
            set(notification, "setClickActionType", int.class, 0);
            set(notification, "setShowTimeType", int.class, 0);
            set(notification, "setTimeZone", String.class, "");
            set(notification, "setCreateTime", long.class, 1L);
            set(notification, "setVerifyRegistrationId", boolean.class, true);
            set(notification, "setRegistrationId", String.class, "synthetic-registration");
            Object message = build(notification);
            byte[] wire = (byte[]) message.getClass().getMethod("toByteArray").invoke(message);
            try (var decoded = McsNotificationMessage.decode(wire)) {
                decoded.requireRecipient("example.synthetic", "synthetic-registration");
                if (!title.equals(decoded.title) || !"synthetic-content".equals(decoded.content))
                    throw mismatch(cases);
            } finally { Arrays.fill(wire, (byte) 0); }
            cases++;
        }
        byte[] key = "synthetic-key-16".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        try {
            for (int length : new int[]{0, 1, 15, 16, 4096}) {
                byte[] plain = new byte[length];
                for (int i = 0; i < length; i++) plain[i] = (byte) i;
                byte[] encrypted = SessionCrypto.encrypt(key, key, plain);
                byte[] original = (byte[]) loader.loadClass("com.heytap.mcs.cipher.AESUtil")
                        .getMethod("decrypt", byte[].class, byte[].class, byte[].class)
                        .invoke(null, key, key, encrypted);
                byte[] independent = SessionCrypto.decrypt(key, key, encrypted);
                try {
                    if (!Arrays.equals(plain, original) || !Arrays.equals(plain, independent))
                        throw mismatch(cases);
                } finally {
                    Arrays.fill(plain, (byte) 0); Arrays.fill(encrypted, (byte) 0);
                    Arrays.fill(original, (byte) 0); Arrays.fill(independent, (byte) 0);
                }
                cases++;
            }
        } finally { Arrays.fill(key, (byte) 0); }
        return cases; // 30 envelopes, five DataMessage, five NotificationMessage, five AES cases.
    }

    private static Object builder(ClassLoader loader, String model) throws Exception {
        return loader.loadClass(PROTO + model).getMethod("newBuilder").invoke(null);
    }

    private static Object build(Object builder) throws Exception {
        return builder.getClass().getMethod("build").invoke(builder);
    }

    private static void set(Object builder, String name, Class<?> type, Object value) throws Exception {
        builder.getClass().getMethod(name, type).invoke(builder, value);
    }

    private static IllegalStateException mismatch(int index) {
        return new IllegalStateException("PUSH_ENVELOPE_MISMATCH_" + index);
    }
}
