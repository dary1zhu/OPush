package com.coloros.mcs;

import java.net.ProtocolException;
import java.util.Arrays;

/** Owned DataMessage wire contract; decoding never dispatches an Intent. */
final class McsDataMessage implements AutoCloseable {
    String appPackage = "", hostPackage = "", appId = "", registrationId = "", description = "", notificationCondition = "";
    byte[] content = new byte[0];
    boolean verifyRegistrationId;
    int messageType = 4, notifyId;
    boolean distinctByContent;
    boolean specialPayload;
    int keepAliveTtl;
    McsNotificationMessage notification;

    static McsDataMessage decode(byte[] input) throws ProtocolException {
        var data = new McsDataMessage();
        try {
            var reader = new McsPushEnvelope.Reader(input);
            int seen = 0;
            while (reader.next()) {
                int field = reader.field();
                if (field >= 1 && field <= 4 || field == 8 || field == 13 || field >= 16 && field <= 24) {
                    if ((seen & (1 << field)) != 0) throw new ProtocolException("DATA_PROTO_DUPLICATE");
                    seen |= 1 << field;
                }
                switch (field) {
                    case 1 -> data.appPackage = reader.text();
                    case 2 -> data.appId = reader.text();
                    case 3 -> data.content = reader.text().getBytes(java.nio.charset.StandardCharsets.UTF_8);
                    case 4 -> data.description = reader.text();
                    case 8 -> data.distinctByContent = reader.number() != 0;
                    case 13 -> data.hostPackage = reader.text();
                    case 15 -> { if (!reader.text().isEmpty()) throw new ProtocolException("DATA_ROUTING_UNSUPPORTED"); }
                    case 16 -> data.verifyRegistrationId = reader.number() != 0;
                    case 17 -> data.registrationId = reader.text();
                    case 18 -> data.notifyId = McsNotificationMessage.int32(reader.number());
                    case 19 -> {
                        long type = reader.number();
                        if (type < 0 || type > Integer.MAX_VALUE)
                            throw new ProtocolException("DATA_PROTO_TYPE");
                        data.messageType = (int) type;
                    }
                    case 20 -> data.notificationCondition = reader.text();
                    case 21 -> {
                        byte[] nested = reader.bytes();
                        try { data.notification = McsNotificationMessage.decode(nested); }
                        finally { Arrays.fill(nested, (byte) 0); }
                    }
                    case 22, 23 -> {
                        byte[] special = reader.bytes();
                        Arrays.fill(special, (byte) 0); data.specialPayload = true;
                    }
                    case 24 -> {
                        long ttl = reader.number();
                        if (ttl < 0 || ttl > Integer.MAX_VALUE) throw new ProtocolException("DATA_KEEP_ALIVE");
                        data.keepAliveTtl = (int) ttl;
                    }
                    default -> reader.skip();
                }
            }
            if ((seen & 30) != 30) throw new ProtocolException("DATA_PROTO_REQUIRED_FIELD");
            return data;
        } catch (ProtocolException | RuntimeException e) {
            data.close();
            throw e;
        }
    }

    String targetPackage() { return hostPackage.isEmpty() ? appPackage : hostPackage; }
    String miniPackage() { return hostPackage.isEmpty() ? "" : appPackage; }

    @Override public void close() {
        Arrays.fill(content, (byte) 0);
        if (notification != null) notification.close();
        appPackage = hostPackage = appId = registrationId = description = notificationCondition = "";
    }
}
