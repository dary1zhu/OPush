package com.coloros.mcs;

import static org.junit.Assert.*;
import static com.coloros.mcs.McsPushEnvelopeTest.*;
import java.net.ProtocolException;
import java.nio.charset.StandardCharsets;
import org.junit.Test;

public class McsNotificationMessageTest {
    @Test public void recordsOnlyFieldNumbersIncludingSkippedExtensionsAndClearsThem() throws Exception {
        byte[] wire = join(fixture(), field(65, field(99, "synthetic-private-extension".getBytes())),
                field(60, "https://images.example/synthetic-private-image".getBytes()));
        var message = McsNotificationMessage.decode(wire);
        assertEquals("1,2,3,4,5,6,10,13,23,60,65", message.wireFields);
        assertFalse(message.wireFields.contains("private"));
        message.close(); assertEquals("", message.wireFields);
    }
    @Test public void readsOptionIconAndOnlyRecordsImageRoleAndUrlPresence() throws Exception {
        byte[] option = join(field(1, "https://images.example/private-icon".getBytes()),
                field(18, join(varint(8), varint(12), field(3, "https://images.example/private-avatar".getBytes()))));
        var m = McsNotificationMessage.decode(join(fixture(), field(65, option)));
        assertEquals("https://images.example/private-icon", m.optionIconUrl);
        assertEquals("1,18", m.optionFields); assertEquals("12:1", m.optionImageTypes);
        m.close(); assertEquals("", m.optionIconUrl); assertEquals("", m.optionImageTypes); assertEquals("", m.optionFields);
        assertThrows(ProtocolException.class, () -> McsNotificationMessage.decode(join(fixture(),
                field(65, join(option, field(1, "duplicate".getBytes()))))));
        assertThrows(ProtocolException.class, () -> McsNotificationMessage.decode(join(fixture(),
                field(65, join(varint(8), varint(1))))));
    }
    @Test public void retainsOptionalLogoAndClearsItWithoutAcceptingAmbiguousWire() throws Exception {
        byte[] wire = join(fixture(), field(14, "https://images.example/avatar?item=合成&size=100".getBytes(StandardCharsets.UTF_8)));
        var m = McsNotificationMessage.decode(wire);
        assertEquals("https://images.example/avatar?item=合成&size=100", m.logoUrl);
        m.close(); assertEquals("", m.logoUrl);
        try (var absent = McsNotificationMessage.decode(fixture())) { assertEquals("", absent.logoUrl); }
        try (var empty = McsNotificationMessage.decode(join(fixture(), field(14, new byte[0])))) { assertEquals("", empty.logoUrl); }
        assertThrows(ProtocolException.class, () -> McsNotificationMessage.decode(join(wire, field(14, new byte[0]))));
        assertThrows(ProtocolException.class, () -> McsNotificationMessage.decode(join(fixture(), varint(14 << 3), varint(1))));
    }
    @Test public void readsContentFlagsNotifyIdAndSwitchVerificationWithoutAmbiguousFields() throws Exception {
        byte[] wire = join(fixture(), varint(19 << 3), varint(1), varint(42 << 3), varint(73),
                varint(49 << 3), varint(1), varint(74 << 3), varint(1));
        try (var m = McsNotificationMessage.decode(wire)) {
            assertTrue(m.distinctByContent); assertTrue(m.filterMessagesContent); assertTrue(m.appNotificationVerify);
            assertEquals(73, m.notifyId); assertEquals(73, m.notificationId(1));
        }
        try (var m = McsNotificationMessage.decode(fixture())) {
            assertEquals(4097, m.notificationId(1)); assertTrue(m.notificationTag().startsWith("opush:"));
        }
        for (int n : new int[]{19, 42, 49, 74}) {
            assertThrows(ProtocolException.class, () -> McsNotificationMessage.decode(join(wire, varint(n << 3), varint(1))));
            assertThrows(ProtocolException.class, () -> McsNotificationMessage.decode(join(fixture(), field(n, new byte[0]))));
        }
        assertThrows(ProtocolException.class, () -> McsNotificationMessage.decode(join(fixture(), varint(42 << 3), varint(0x100000000L))));
    }
    static byte[] fixture() {
        return fixture(0);
    }
    static byte[] fixture(int clickType) {
        return join(field(1, "example.synthetic".getBytes()), field(2, "synthetic-app".getBytes()),
                field(3, "合成标题".getBytes(StandardCharsets.UTF_8)), field(4, "synthetic".getBytes()),
                field(5, new byte[0]), varint(48), varint(clickType), varint(80), varint(0),
                field(13, new byte[0]), varint(184), varint(1));
    }

    @Test public void preservesClickFieldsAndRejectsAmbiguousOrWrongWireTypes() throws Exception {
        byte[] input = join(fixture(4), field(7, "example.synthetic.Detail".getBytes()),
                field(8, "sample://detail/42".getBytes()), field(9, "{\"页面\":\"详情 & +\"}".getBytes(StandardCharsets.UTF_8)));
        var message = McsNotificationMessage.decode(input);
        assertEquals(4, message.clickActionType);
        assertEquals("example.synthetic.Detail", message.clickActionActivity);
        assertEquals("sample://detail/42", message.clickActionUrl);
        assertEquals("{\"页面\":\"详情 & +\"}", message.actionParameters);
        message.close();
        assertEquals("", message.actionParameters); assertEquals("", message.clickActionUrl);
        assertEquals("", message.clickActionActivity); assertEquals(0, message.clickActionType);
        for (int fieldNumber : new int[]{7, 8, 9}) {
            assertThrows(ProtocolException.class, () -> McsNotificationMessage.decode(join(input, field(fieldNumber, new byte[0]))));
            assertThrows(ProtocolException.class, () -> McsNotificationMessage.decode(join(fixture(), varint(fieldNumber << 3), varint(1))));
        }
    }

    @Test public void requiresOwnRecipientAndClearsReferencesAfterUse() throws Exception {
        McsNotificationMessage message = McsNotificationMessage.decode(fixture());
        assertEquals("合成标题", message.title);
        message.requireRecipient("example.synthetic", "own-registration");
        assertThrows(ProtocolException.class, () -> message.requireRecipient("another.app", "own-registration"));
        assertThrows(ProtocolException.class, () -> message.requireRecipient("example.synthetic", ""));
        message.close();
        assertEquals("", message.content);
        assertEquals("", message.title);
    }

    @Test public void retainsRequestedChannelAndRejectsDuplicateWrongWireOrInvalidId() throws Exception {
        byte[] valid = join(fixture(), field(30, "messages_通知".getBytes(StandardCharsets.UTF_8)));
        var m = McsNotificationMessage.decode(valid);
        assertEquals("messages_通知", m.channelId); m.close(); assertEquals("", m.channelId);
        for (byte[] invalid : new byte[][]{join(valid, field(30, new byte[0])),
                join(fixture(), varint(30 << 3), varint(1)),
                join(fixture(), field(30, "bad\u0000id".getBytes())),
                join(fixture(), field(30, "x".repeat(1001).getBytes()))})
            assertThrows(ProtocolException.class, () -> McsNotificationMessage.decode(invalid));
    }

    @Test public void refusesMismatchedRegistrationAmbiguityAndUnsupportedRouting() throws Exception {
        try (var message = McsNotificationMessage.decode(join(fixture(),
                varint(320), varint(1), field(41, "different-registration".getBytes())))) {
            assertThrows(ProtocolException.class, () -> message.requireRecipient("example.synthetic", "own"));
        }
        for (byte[] invalid : new byte[][]{new byte[0],
                join(fixture(), field(1, "duplicate".getBytes())),
                join(fixture(), field(24, "bad host".getBytes())),
                join(fixture(), field(39, "another.app".getBytes()))}) {
            assertThrows(ProtocolException.class, () -> McsNotificationMessage.decode(invalid));
        }
    }
    @Test public void miniRecipientUsesVerifiedHostPartition() throws Exception {
        try (var message = McsNotificationMessage.decode(join(fixture(), field(24, "example.host".getBytes())))) {
            assertEquals("example.host", message.targetPackage());
            assertEquals("example.synthetic", message.miniPackage());
            message.requireRecipient("example.synthetic", "synthetic-mini-registration");
        }
    }

    @Test public void decodesSecondaryClickAndServiceChannelFields() throws Exception {
        byte[] wire = join(fixture(0), varint(56 << 3), varint(2),
                field(57, "example.synthetic.Secondary".getBytes()),
                field(58, "https://example.test/次?q=+".getBytes(StandardCharsets.UTF_8)),
                field(59, "{\"名称\":\"中文 & +\"}".getBytes(StandardCharsets.UTF_8)),
                field(79, "service_频道".getBytes(StandardCharsets.UTF_8)));
        try (var message = McsNotificationMessage.decode(wire)) {
            assertEquals(2, message.secondaryActionType);
            assertEquals("example.synthetic.Secondary", message.secondaryActionActivity);
            assertEquals("https://example.test/次?q=+", message.secondaryActionUrl);
            assertEquals("{\"名称\":\"中文 & +\"}", message.secondaryActionParameters);
            assertEquals("service_频道", message.serviceChannelId);
        }
        for (int fieldNumber : new int[]{56, 57, 58, 59, 79}) {
            assertThrows(ProtocolException.class, () -> McsNotificationMessage.decode(join(wire,
                    fieldNumber == 56 ? varint(56 << 3) : field(fieldNumber, new byte[0]),
                    varint(fieldNumber == 56 ? 1 : 0))));
        }
    }
}
