package com.coloros.mcs;

import static org.junit.Assert.*;
import static com.coloros.mcs.McsPushEnvelopeTest.*;
import java.net.ProtocolException;
import java.nio.charset.StandardCharsets;
import org.junit.Test;

public class McsDataMessageTest {
    @Test public void extractsRecipientAndKeepsContentInClearableMemory() throws Exception {
        byte[] content;
        try (var data = McsDataMessage.decode(join(field(1, "test.app".getBytes()),
                field(2, "app-id".getBytes()), field(3, "合成".getBytes(StandardCharsets.UTF_8)),
                field(4, new byte[0]),
                varint(128), varint(1), field(17, "synthetic-registration".getBytes()),
                varint(152), varint(7)))) {
            assertEquals("test.app", data.appPackage);
            assertEquals("app-id", data.appId);
            assertTrue(data.verifyRegistrationId);
            assertEquals("synthetic-registration", data.registrationId);
            assertEquals(7, data.messageType);
            content = data.content;
            assertEquals("合成", new String(content, StandardCharsets.UTF_8));
        }
        assertArrayEquals(new byte[content.length], content);
    }

    @Test public void requiresRecipientContentAndDescriptionPresence() throws Exception {
        for (int omitted = 1; omitted <= 4; omitted++) {
            byte[][] parts = new byte[3][];
            int at = 0;
            for (int field = 1; field <= 4; field++)
                if (field != omitted) parts[at++] = field(field, new byte[0]);
            assertEquals("DATA_PROTO_REQUIRED_FIELD", assertThrows(ProtocolException.class,
                    () -> McsDataMessage.decode(join(parts))).getMessage());
        }
        try (var data = McsDataMessage.decode(join(field(1, new byte[0]), field(2, new byte[0]),
                field(3, new byte[0]), field(4, new byte[0])))) {
            assertEquals("", data.appPackage);
        }
    }

    @Test public void rejectsAmbiguousRecipientAndMalformedFields() {
        assertThrows(ProtocolException.class, () -> McsDataMessage.decode(join(
                field(1, "a".getBytes()), field(1, "b".getBytes()))));
        assertThrows(ProtocolException.class, () -> McsDataMessage.decode(new byte[]{10, 100}));
        assertThrows(ProtocolException.class, () -> McsDataMessage.decode(join(
                varint(152), varint(-1))));
    }
}
