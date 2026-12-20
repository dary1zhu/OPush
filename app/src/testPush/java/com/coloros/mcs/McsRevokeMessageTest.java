package com.coloros.mcs;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static com.coloros.mcs.McsPushEnvelopeTest.*;

import java.net.ProtocolException;
import org.junit.Test;

public class McsRevokeMessageTest {
    @Test public void decodesTargetAndRevokeSelectors() throws Exception {
        try (var message = McsRevokeMessage.decode(join(
                number(1, 3), text(2, "message-to-revoke"), text(3, "task-to-revoke"),
                text(4, "example.app"), text(5, "app-id"), number(6, 2),
                number(8, 42), text(9, "1")))) {
            assertEquals(3, message.revokeType);
            assertEquals("message-to-revoke", message.revokeMessageId);
            assertEquals("task-to-revoke", message.revokeTaskId);
            assertEquals("example.app", message.targetPackage());
            assertEquals("app-id", message.appId);
            assertEquals(2, message.level);
            assertEquals(42, message.notifyId);
            assertEquals("1", message.messageType);
        }
    }

    @Test public void miniProgramHostBecomesTargetAndOuterPackageBecomesMini() throws Exception {
        try (var message = McsRevokeMessage.decode(join(
                number(1, 1), text(4, "example.mini"), text(10, "example.host")))) {
            assertEquals("example.host", message.targetPackage());
            assertEquals("example.mini", message.miniPackage());
            assertEquals(1, message.level);
        }
    }

    @Test public void rejectsMissingTargetDuplicateFieldsAndOverflow() {
        assertEquals("REVOKE_TARGET", assertThrows(ProtocolException.class,
                () -> McsRevokeMessage.decode(join(number(1, 3)))).getMessage());
        assertEquals("REVOKE_PROTO_DUPLICATE", assertThrows(ProtocolException.class,
                () -> McsRevokeMessage.decode(join(text(4, "a.app"), text(4, "b.app")))).getMessage());
        assertThrows(ProtocolException.class, () -> McsRevokeMessage.decode(join(
                text(4, "a.app"), number(8, 0x1_0000_0000L))));
    }
}
