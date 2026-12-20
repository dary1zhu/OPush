package com.coloros.mcs;

import static org.junit.Assert.*;
import java.io.ByteArrayOutputStream;
import java.net.ProtocolException;
import org.junit.Test;

public class McsPushEnvelopeTest {
    static byte[] join(byte[]... parts) {
        var out = new ByteArrayOutputStream();
        for (byte[] part : parts) out.writeBytes(part);
        return out.toByteArray();
    }

    static byte[] varint(long value) {
        var out = new ByteArrayOutputStream();
        do {
            int octet = (int) (value & 127);
            value >>>= 7;
            out.write(value == 0 ? octet : octet | 128);
        } while (value != 0);
        return out.toByteArray();
    }

    static byte[] field(int number, byte[] value) {
        return join(varint((number << 3) | 2), varint(value.length), value);
    }

    static byte[] text(int number, String value) {
        return field(number, value.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    static byte[] number(int number, long value) {
        return join(varint(number << 3), varint(value));
    }

    static byte[] wrap(byte[] push) { return field(1, field(3, push)); }

    @Test public void ordinaryPushDecodesSequenceSeparatelyFromBusinessIdAndClearsContent() throws Exception {
        byte[] wire = wrap(join(new byte[]{8, 123}, field(2, "id-999".getBytes()),
                field(4, "data".getBytes()), field(5, new byte[]{1, 2, 3})));
        byte[] content;
        try (var result = McsPushEnvelope.decode(wire)) {
            assertEquals(1, result.messages.size());
            var push = result.messages.get(0);
            assertTrue(push.hasSequence);
            assertEquals(123, push.sequence);
            assertEquals("id-999", push.messageId);
            assertEquals("data", push.type);
            content = push.content;
            assertArrayEquals(new byte[]{1, 2, 3}, content);
        }
        assertArrayEquals(new byte[3], content);
    }

    @Test public void acceptsUnsignedTagUnknownFieldsAndIntMaxSequence() throws Exception {
        var wire = wrap(join(new byte[]{8}, varint(Integer.MAX_VALUE),
                field(4, new byte[0]), field(5, new byte[0]),
                varint(0xfffffff8L), varint(42)));
        try (var result = McsPushEnvelope.decode(wire)) {
            assertEquals(Integer.MAX_VALUE, result.messages.get(0).sequence);
        }
    }

    @Test public void rejectsInvalidVarintsLengthsUtf8WireTypesAndSequences() {
        for (byte[] wire : new byte[][]{
                {0}, {10, 127}, {10, -1, -1, -1, -1, 127},
                wrap(new byte[]{8, -128}), wrap(join(new byte[]{8}, varint(-1))),
                wrap(join(new byte[]{8}, varint(2147483648L))),
                wrap(new byte[]{13, 0, 0, 0, 0}), wrap(field(2, new byte[]{(byte) 0xff})),
                wrap(new byte[]{8, -1, -1, -1, -1, -1, -1, -1, -1, -1, 2}),
                wrap(new byte[]{51})
        }) assertThrows(ProtocolException.class, () -> McsPushEnvelope.decode(wire));
    }

    @Test public void skipsUnsupportedEnvelopeVariantsWithoutBlockingKnownItems() throws Exception {
        for (byte[][] fixture : new byte[][][]{
                {field(1, field(1, new byte[0]))},
                {field(1, field(2, new byte[0]))},
                {field(1, field(4, new byte[0]))},
                {field(1, new byte[0])}
        }) {
            byte[] normal = wrap(join(new byte[]{8, 1}, field(4, "1".getBytes()), field(5, new byte[0])));
            try (var result = McsPushEnvelope.decode(join(join(fixture), normal))) {
                assertEquals(1, result.messages.size());
                assertEquals(1, result.skippedItems);
                assertEquals(1, result.skippedVariants.size());
            }
        }
        try (var result = McsPushEnvelope.decode(join(
                field(1, field(1, new byte[0])), field(1, field(4, new byte[0]))))) {
            assertEquals(0, result.messages.size());
            assertEquals(2, result.skippedItems);
            assertEquals(java.util.Set.of("BROADCAST_NOTIFICATION", "INSTANT_PUSH"),
                    result.skippedVariants);
        }
    }

    @Test public void ambiguousPushItemsRemainRejected() {
        for (byte[] wire : new byte[][]{
                wrap(new byte[]{8, 1, 8, 2}),
                field(1, join(field(3, new byte[0]), field(3, new byte[0]))),
                field(1, join(field(3, new byte[0]), field(1, new byte[0]))),
                field(1, join(field(4, new byte[0]), field(1, new byte[0])))
        }) assertThrows(ProtocolException.class, () -> McsPushEnvelope.decode(wire));
    }

    @Test public void supportMcsVersionIsExposedForReceiptPolicy() throws Exception {
        byte[] wire = wrap(join(new byte[]{8, 7}, field(4, "1".getBytes()),
                field(5, new byte[0]), number(9, 53605)));
        try (var result = McsPushEnvelope.decode(wire)) {
            var push = result.messages.get(0);
            assertTrue(push.hasSupportMcsVersion);
            assertEquals(53605, push.supportMcsVersion);
        }
    }

    @Test public void enforcesMessagePayloadAndFieldBudgets() {
        byte[][] messages = new byte[129][];
        java.util.Arrays.fill(messages, field(1, new byte[0]));
        assertEquals("PUSH_PROTO_MESSAGE_LIMIT", assertThrows(ProtocolException.class,
                () -> McsPushEnvelope.decode(join(messages))).getMessage());
        assertThrows(IllegalArgumentException.class,
                () -> McsPushEnvelope.decode(new byte[65537]));
        byte[] fields = new byte[2050];
        for (int i = 0; i < fields.length; i += 2) { fields[i] = 16; fields[i + 1] = 0; }
        assertThrows(ProtocolException.class, () -> McsPushEnvelope.decode(fields));
    }

    @Test public void everyTruncatedContentIsRejected() throws Exception {
        byte[] wire = wrap(join(new byte[]{8, 1}, field(4, new byte[0]), field(5, new byte[512])));
        try (var complete = McsPushEnvelope.decode(wire)) {
            assertEquals(512, complete.messages.get(0).content.length);
        }
        for (int i = 1; i < wire.length; i++) {
            byte[] truncated = java.util.Arrays.copyOf(wire, i);
            assertThrows(ProtocolException.class, () -> McsPushEnvelope.decode(truncated));
        }
    }

    @Test public void requiredFieldsMustBePresentEvenWhenDefaultValuesAreValid() throws Exception {
        for (byte[] incomplete : new byte[][]{
                {34, 0, 42, 0}, {8, 0, 42, 0}, {8, 0, 34, 0}
        }) assertEquals("PUSH_PROTO_REQUIRED_FIELD", assertThrows(ProtocolException.class,
                () -> McsPushEnvelope.decode(wrap(incomplete))).getMessage());
        try (var complete = McsPushEnvelope.decode(wrap(new byte[]{8, 0, 34, 0, 42, 0}))) {
            assertTrue(complete.messages.get(0).hasSequence);
        }
    }
}
