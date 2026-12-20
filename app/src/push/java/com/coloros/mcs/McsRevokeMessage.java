package com.coloros.mcs;

import java.net.ProtocolException;

/** Owned Push.type=6 revoke payload. */
final class McsRevokeMessage implements AutoCloseable {
    String appPackage = "", hostPackage = "", appId = "", revokeMessageId = "";
    String revokeTaskId = "", messageType = "";
    int revokeType, notifyId;
    int level = 1;

    static McsRevokeMessage decode(byte[] input) throws ProtocolException {
        var message = new McsRevokeMessage();
        int seen = 0;
        try {
            var reader = new McsPushEnvelope.Reader(input);
            while (reader.next()) {
                int field = reader.field();
                if (field >= 1 && field <= 10 && field != 7) {
                    if ((seen & (1 << field)) != 0) throw new ProtocolException("REVOKE_PROTO_DUPLICATE");
                    seen |= 1 << field;
                }
                switch (field) {
                    case 1 -> message.revokeType = int32(reader.number(), "REVOKE_TYPE");
                    case 2 -> message.revokeMessageId = reader.text();
                    case 3 -> message.revokeTaskId = reader.text();
                    case 4 -> message.appPackage = reader.text();
                    case 5 -> message.appId = reader.text();
                    case 6 -> message.level = int32(reader.number(), "REVOKE_LEVEL");
                    case 8 -> message.notifyId = int32(reader.number(), "REVOKE_NOTIFY_ID");
                    case 9 -> message.messageType = reader.text();
                    case 10 -> message.hostPackage = reader.text();
                    default -> reader.skip();
                }
            }
            if (message.targetPackage().isEmpty())
                throw new ProtocolException("REVOKE_TARGET");
            return message;
        } catch (ProtocolException | RuntimeException failure) {
            message.close();
            throw failure;
        }
    }

    private static int int32(long value, String error) throws ProtocolException {
        if (value != (int) value && (value < 0 || value > 0xffffffffL))
            throw new ProtocolException(error);
        return (int) value;
    }

    String targetPackage() {
        return hostPackage.isEmpty() ? appPackage : hostPackage;
    }

    String miniPackage() {
        return hostPackage.isEmpty() ? "" : appPackage;
    }

    @Override public void close() {
        appPackage = hostPackage = appId = revokeMessageId = "";
        revokeTaskId = messageType = "";
        revokeType = notifyId = 0;
        level = 1;
    }
}
