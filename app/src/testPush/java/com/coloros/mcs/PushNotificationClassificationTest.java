package com.coloros.mcs;

import static org.junit.Assert.*;
import static com.coloros.mcs.McsPushEnvelopeTest.*;
import java.net.ProtocolException;
import java.nio.charset.StandardCharsets;
import org.junit.Test;

public class PushNotificationClassificationTest {
    @Test public void officialCodesStaySeparateAndLegacyCommercialIsNotGuessedFromText() throws Exception {
        for (var kind : PushNotificationClassification.values()) {
            try (var m = McsNotificationMessage.decode(join(McsNotificationMessageTest.fixture(), text(64, kind.name())))) {
                assertEquals(kind, PushNotificationClassification.from(m));
                if (kind != PushNotificationClassification.NORMAL)
                    assertNotEquals(PushNotificationClassification.NORMAL.channelId(m.appPackage), kind.channelId(m.appPackage));
                assertEquals(kind.channelName, PushNotificationClassification.managedName(kind.channelId(m.appPackage)));
            }
        }
        try (var m = McsNotificationMessage.decode(join(McsNotificationMessageTest.fixture(), varint(67 << 3), varint(1)))) {
            assertEquals(PushNotificationClassification.MARKETING, PushNotificationClassification.from(m));
            m.secondClassify = "IM";
            assertEquals(PushNotificationClassification.IM, PushNotificationClassification.from(m));
            m.close(); assertEquals("", m.secondClassify); assertFalse(m.isCommercial);
        }
        var unknown = new McsNotificationMessage(); unknown.firstClassify = "FUTURE_CODE";
        unknown.title = "营销广告";
        assertEquals(PushNotificationClassification.NORMAL, PushNotificationClassification.from(unknown));
    }
    @Test public void classifiedWireChannelTakesPriorityAndMalformedFieldsAreRejected() throws Exception {
        byte[] good = join(McsNotificationMessageTest.fixture(), text(30, "old"), text(63, "COMMUNICATION"),
                text(64, "ORDER"), text(72, "server_orders"));
        var m = McsNotificationMessage.decode(good);
        assertEquals("server_orders", PushNotificationClassification.requestedChannel(m));
        assertEquals(PushNotificationClassification.ORDER, PushNotificationClassification.from(m));
        m.close(); assertEquals("", m.classifyChannelId); assertEquals("", m.firstClassify);
        for (int field : new int[]{63, 64, 72})
            assertThrows(ProtocolException.class, () -> McsNotificationMessage.decode(join(good, text(field, "duplicate"))));
        assertThrows(ProtocolException.class, () -> McsNotificationMessage.decode(join(McsNotificationMessageTest.fixture(), text(67, "wrong-wire"))));
    }
    private static byte[] text(int n, String value) { return field(n, value.getBytes(StandardCharsets.UTF_8)); }
}
