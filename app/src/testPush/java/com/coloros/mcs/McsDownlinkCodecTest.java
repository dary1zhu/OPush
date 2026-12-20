package com.coloros.mcs;

import static org.junit.Assert.*;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.ProtocolException;
import org.junit.Test;

public class McsDownlinkCodecTest {
    @Test public void cursorRequestRepliesWithExistingCursorOnly() throws Exception {
        try (var request = McsDownlinkCodec.readPublish(new ByteArrayInputStream(
                new byte[]{0x33, 4, 0, 1, 0, 1}), 16)) {
            assertArrayEquals(new byte[]{0x42, 6, 0, 1, 0, 0, 0, 7},
                    McsDownlinkCodec.cursorReply(request, 7));
            assertTrue(McsDownlinkCodec.isCursorRequest(request));
            assertNull(McsDownlinkCodec.cursorReply(request, -1));
            assertThrows(IllegalArgumentException.class, () -> McsDownlinkCodec.cursorReply(request, -2));
        }
        for (byte[] wire : new byte[][]{
                {0x33, 4, 0, 1, 0, 2}, {0x33, 4, 0, 2, 0, 1},
                {0x33, 5, 0, 1, 0, 1, 7}}) {
            try (var publish = McsDownlinkCodec.readPublish(new ByteArrayInputStream(wire), 16)) {
                assertNull(McsDownlinkCodec.cursorReply(publish, 7));
            }
        }
    }

    @Test public void decodesObservedPublishShapeAndLeavesCoalescedFrame() throws Exception {
        byte[] first = {0x33, 7, 0x12, 0x34, 0x00, 0x7d, 1, 2, 3};
        byte[] second = {0x33, 4, 0, 1, 0, 2};
        byte[] joined = new byte[first.length + second.length];
        System.arraycopy(first, 0, joined, 0, first.length);
        System.arraycopy(second, 0, joined, first.length, second.length);
        var input = new ByteArrayInputStream(joined);
        var publish = McsDownlinkCodec.readPublish(input, 64);
        assertEquals(0x1234, publish.channelId);
        assertEquals(0x007d, publish.messageType);
        assertArrayEquals(new byte[]{1, 2, 3}, publish.payload);
        assertEquals(second.length, input.available());
        var next = McsDownlinkCodec.readPublish(input, 64);
        assertEquals(1, next.channelId);
        assertEquals(2, next.messageType);
        assertEquals(0, next.payload.length);
    }

    @Test public void supportsMultiByteRemainingLengthAndFragmentedReads() throws Exception {
        byte[] frame = new byte[1 + 2 + 130];
        frame[0] = 0x33;
        frame[1] = (byte) 0x82;
        frame[2] = 0x01;
        frame[3] = 0x01;
        frame[4] = 0x02;
        frame[5] = 0x03;
        frame[6] = 0x04;
        var input = new ByteArrayInputStream(frame) {
            @Override public int read(byte[] b, int off, int len) {
                return super.read(b, off, Math.min(1, len));
            }
        };
        var publish = McsDownlinkCodec.readPublish(input, 130);
        assertEquals(130 - 4, publish.payload.length);
        assertEquals(0x0102, publish.channelId);
        assertEquals(0x0304, publish.messageType);
    }

    @Test public void rejectsMalformedHeaderLengthAndPayloadBeforeReadingBody() {
        assertEquals("PUBLISH_TYPE_2", assertThrows(ProtocolException.class,
                () -> McsDownlinkCodec.readPublish(new ByteArrayInputStream(new byte[]{0x20}), 10)).getMessage());
        assertEquals("PUBLISH_HEADER_FLAGS", assertThrows(ProtocolException.class,
                () -> McsDownlinkCodec.readPublish(new ByteArrayInputStream(new byte[]{0x36, 0}), 10)).getMessage());
        assertEquals("PUBLISH_LENGTH", assertThrows(ProtocolException.class,
                () -> McsDownlinkCodec.readPublish(new ByteArrayInputStream(new byte[]{0x33, 3, 0, 1, 0}), 10)).getMessage());
        var oversized = new ByteArrayInputStream(new byte[]{0x33, 5, 0, 1, 0, 2, 9});
        assertEquals("PUBLISH_PAYLOAD_LIMIT", assertThrows(ProtocolException.class,
                () -> McsDownlinkCodec.readPublish(oversized, 0)).getMessage());
        assertEquals(5, oversized.available());
    }

    @Test public void rejectsTruncationAtEveryFrameBoundary() {
        byte[] frame = {0x33, 7, 0x12, 0x34, 0, 0x7d, 1, 2, 3};
        for (int length = 0; length < frame.length; length++) {
            final byte[] truncated = java.util.Arrays.copyOf(frame, length);
            assertThrows(IOException.class, () -> McsDownlinkCodec.readPublish(
                    new ByteArrayInputStream(truncated), 64));
        }
    }

    @Test public void encodesObservedPubAckShape() {
        assertArrayEquals(new byte[]{0x42, 6, 0x12, 0x34, 1, 2, 3, 4},
                McsDownlinkCodec.pubAck(0x1234, 0x01020304));
        assertThrows(IllegalArgumentException.class, () -> McsDownlinkCodec.pubAck(-1, 1));
        assertThrows(IllegalArgumentException.class, () -> McsDownlinkCodec.pubAck(0x10000, 1));
        assertArrayEquals(new byte[]{0x42, 6, 0, 1, 0, 0, 0, 0}, McsDownlinkCodec.pubAck(1, 0));
        assertThrows(IllegalArgumentException.class, () -> McsDownlinkCodec.pubAck(1, -1));
        assertArrayEquals(new byte[]{0x42, 6, -1, -1, 127, -1, -1, -1},
                McsDownlinkCodec.pubAck(65535, Integer.MAX_VALUE));
    }

    @Test public void acceptsPublishFlagsExceptReservedQosAndKeepsUnsignedFields() throws Exception {
        for (int header = 0x30; header <= 0x3f; header++) {
            var input = new ByteArrayInputStream(new byte[]{(byte) header, 4, -1, -1, -1, -1});
            if ((header & 6) == 6) {
                assertThrows(ProtocolException.class, () -> McsDownlinkCodec.readPublish(input, 0));
                assertEquals(5, input.available());
            } else try (var frame = McsDownlinkCodec.readPublish(input, 0)) {
                assertEquals(header, frame.header);
                assertEquals(65535, frame.channelId);
                assertEquals(65535, frame.messageType);
            }
        }
    }

    @Test public void boundsFourByteLengthAndRejectsContinuationBeyondFourthByte() {
        var input = new ByteArrayInputStream(new byte[]{0x30, -1, -1, -1, 127, 9});
        assertEquals("PUBLISH_PAYLOAD_LIMIT", assertThrows(ProtocolException.class,
                () -> McsDownlinkCodec.readPublish(input, 1024)).getMessage());
        assertEquals(1, input.available());
        var malformed = new ByteArrayInputStream(new byte[]{0x30, -1, -1, -1, -1, 0, 9});
        assertEquals("PUBLISH_REMAINING_LENGTH", assertThrows(ProtocolException.class,
                () -> McsDownlinkCodec.readPublish(malformed, 1024)).getMessage());
        assertEquals(2, malformed.available());
        assertThrows(IllegalArgumentException.class, () -> McsDownlinkCodec.readPublish(input, -1));
    }

    @Test public void closingPublishClearsPayloadAndZeroLengthReadsStillProgress() throws Exception {
        var input = new ByteArrayInputStream(new byte[]{0x33, 6, 0, 1, 0, 2, 7, 8}) {
            @Override public int read(byte[] b, int off, int len) { return 0; }
        };
        var frame = McsDownlinkCodec.readPublish(input, 2);
        assertArrayEquals(new byte[]{7, 8}, frame.payload);
        frame.close();
        assertArrayEquals(new byte[2], frame.payload);
    }
}
