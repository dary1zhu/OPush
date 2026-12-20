package com.coloros.mcs;

import static org.junit.Assert.*;
import java.io.ByteArrayInputStream;
import java.io.EOFException;
import java.net.ProtocolException;
import org.junit.Test;

public class McsSessionResponseTest {
    @Test public void readsOnlyOneShortFrameFromCoalescedResponses() throws Exception {
        var input = new ByteArrayInputStream(new byte[]{0x20, 2, 1, 0, (byte) 0xd0, 0});
        assertEquals(0, McsSessionResponse.connAck(input));
        assertEquals(2, input.available());
        McsSessionResponse.pingResponse(input);
        assertEquals(0, input.available());
        assertEquals(5, McsSessionResponse.connAck(new ByteArrayInputStream(new byte[]{0x20, 2, 0, 5})));
    }

    @Test public void rejectsTruncationAtEveryBoundaryAndMalformedFrames() {
        byte[] frame = {0x20, 2, 0, 0};
        for (int n = 0; n < frame.length; n++) {
            final int length = n;
            assertThrows(EOFException.class, () -> McsSessionResponse.connAck(
                    new ByteArrayInputStream(java.util.Arrays.copyOf(frame, length))));
        }
        for (byte[] invalid : new byte[][]{{0x20, 3}, {0x20, (byte) 0x82, 0}, {0x26, 2, 0, 0},
                {0x20, 2, 0, 100}, {0x20, 2, 0, 6}, {(byte) 0xd0, 0}})
            assertThrows(ProtocolException.class, () -> McsSessionResponse.connAck(new ByteArrayInputStream(invalid)));
        assertThrows(ProtocolException.class, () -> McsSessionResponse.pingResponse(
                new ByteArrayInputStream(new byte[]{(byte) 0xd0, 1})));
    }

    @Test public void unexpectedMessageStopsBeforeReadingItsLengthOrPrivateBody() {
        var input = new ByteArrayInputStream(new byte[]{0x30, 3, 1, 2, 3});
        assertThrows(ProtocolException.class, () -> McsSessionResponse.connAck(input));
        assertEquals(4, input.available());
    }

    @Test public void recognizesOnlySampleDefinedCodesAndReportsFixedMismatchCategories() throws Exception {
        for (int code = 0; code < 256; code++) {
            var input = new ByteArrayInputStream(new byte[]{0x20, 2, 0, (byte) code});
            if (code <= 5 || code >= 101 && code <= 103) {
                assertEquals(code, McsSessionResponse.connAck(input));
            } else {
                assertEquals("CONNACK_CODE", assertThrows(ProtocolException.class,
                        () -> McsSessionResponse.connAck(input)).getMessage());
            }
        }
        byte[][] malformed = {{0x30, 0}, {0x20, 3}, {0x20, 2, 0, 100}, {0x26, 2, 0, 0}};
        String[] categories = {"CONNACK_TYPE_3", "CONNACK_LENGTH", "CONNACK_CODE", "CONNACK_HEADER_FLAGS"};
        for (int i = 0; i < malformed.length; i++) {
            var input = new ByteArrayInputStream(malformed[i]);
            assertEquals(categories[i], assertThrows(ProtocolException.class,
                    () -> McsSessionResponse.connAck(input)).getMessage());
        }
        assertEquals("PINGRESP_TYPE_3", assertThrows(ProtocolException.class,
                () -> McsSessionResponse.pingResponse(new ByteArrayInputStream(new byte[]{0x30, 0}))).getMessage());
        assertEquals("PINGRESP_LENGTH", assertThrows(ProtocolException.class,
                () -> McsSessionResponse.pingResponse(new ByteArrayInputStream(new byte[]{(byte) 0xd0, 1}))).getMessage());
    }

    @Test public void acceptsOnlyControlTypesAndSampleDefinedHeaderFlags() throws Exception {
        int connAckHeaders = 0, pingHeaders = 0;
        for (int header = 0; header < 256; header++) {
            var connAck = new ByteArrayInputStream(new byte[]{(byte) header, 2, 0, 0});
            var ping = new ByteArrayInputStream(new byte[]{(byte) header, 0});
            if (header >>> 4 == 2 && (header & 6) != 6) {
                assertEquals(0, McsSessionResponse.connAck(connAck));
                connAckHeaders++;
            } else {
                var error = assertThrows(ProtocolException.class, () -> McsSessionResponse.connAck(connAck));
                assertEquals(header >>> 4 == 2 ? "CONNACK_HEADER_FLAGS" : "CONNACK_TYPE_" + (header >>> 4),
                        error.getMessage());
                assertEquals(3, connAck.available());
            }
            if (header >>> 4 == 13 && (header & 6) != 6) {
                McsSessionResponse.pingResponse(ping);
                pingHeaders++;
            } else {
                assertThrows(ProtocolException.class, () -> McsSessionResponse.pingResponse(ping));
                assertEquals(1, ping.available());
            }
        }
        assertEquals(12, connAckHeaders);
        assertEquals(12, pingHeaders);
    }

    @Test public void waitsForActualPingAfterBoundedRepeatedConnacks() throws Exception {
        var input = new ByteArrayInputStream(new byte[]{0x20, 2, 0, 0, 0x29, 2, 0, 0, (byte) 0xd0, 0, 0x30});
        assertEquals(2, McsSessionResponse.awaitPingResponse(input));
        assertEquals(1, input.available());
        assertEquals(0, McsSessionResponse.awaitPingResponse(new ByteArrayInputStream(new byte[]{(byte) 0xd0, 0})));
    }

    @Test public void pingWaitRejectsExcessControlsRefusalAndPrivateBody() {
        var repeated = new ByteArrayInputStream(new byte[]{
                0x20, 2, 0, 0, 0x20, 2, 0, 0, 0x20, 2, 0, 0, 0x20, 2, 0, 0, (byte) 0xd0, 0});
        assertEquals("PING_CONTROL_LIMIT", assertThrows(ProtocolException.class,
                () -> McsSessionResponse.awaitPingResponse(repeated)).getMessage());
        assertEquals(2, repeated.available());
        var refusal = assertThrows(McsSessionResponse.Refused.class,
                () -> McsSessionResponse.awaitPingResponse(new ByteArrayInputStream(new byte[]{0x20, 2, 0, 101})));
        assertEquals("PING_REPEATED_CONNACK_REFUSED", refusal.getMessage());
        assertEquals(101, refusal.code);
        var message = new ByteArrayInputStream(new byte[]{0x30, 3, 1, 2, 3});
        assertEquals("PINGRESP_TYPE_3", assertThrows(ProtocolException.class,
                () -> McsSessionResponse.awaitPingResponse(message)).getMessage());
        assertEquals(4, message.available());
    }

    @Test public void ackVariableFlagsDoNotChangeSampleDefinedReturnCode() throws Exception {
        for (int flags = 0; flags < 256; flags++) {
            for (int code : new int[]{0, 1, 2, 3, 4, 5, 101, 102, 103})
                assertEquals(code, McsSessionResponse.connAck(new ByteArrayInputStream(
                        new byte[]{0x20, 2, (byte) flags, (byte) code})));
        }
    }

    @Test public void settlingDistinguishesIdleBoundaryFromPartialControlAndRefusal() throws Exception {
        java.io.InputStream idle = new java.io.InputStream() {
            @Override public int read() throws java.io.IOException { throw new java.net.SocketTimeoutException(); }
        };
        assertEquals(0, McsSessionResponse.awaitConnAckQuiet(idle));
        java.io.InputStream partial = new java.io.InputStream() {
            boolean header;
            @Override public int read() throws java.io.IOException {
                if (!header) { header = true; return 0x20; }
                throw new java.net.SocketTimeoutException();
            }
        };
        assertThrows(java.net.SocketTimeoutException.class, () -> McsSessionResponse.awaitConnAckQuiet(partial));
        var refusal = assertThrows(McsSessionResponse.Refused.class,
                () -> McsSessionResponse.awaitConnAckQuiet(new ByteArrayInputStream(new byte[]{0x20, 2, 0, 3})));
        assertEquals(3, refusal.code);
        assertEquals("SETTLE_CONNACK_REFUSED", refusal.getMessage());
        var message = new ByteArrayInputStream(new byte[]{0x30, 3, 1, 2, 3});
        assertThrows(ProtocolException.class, () -> McsSessionResponse.awaitConnAckQuiet(message));
        assertEquals(4, message.available());
        var repeated = new ByteArrayInputStream(new byte[]{
                0x20, 2, 0, 0, 0x20, 2, 0, 0, 0x20, 2, 0, 0, 0x20, 2, 0, 0, 0x30});
        assertEquals("SETTLE_CONTROL_LIMIT", assertThrows(ProtocolException.class,
                () -> McsSessionResponse.awaitConnAckQuiet(repeated)).getMessage());
        assertEquals(1, repeated.available());
    }
}
