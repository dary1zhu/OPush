package com.coloros.mcs;

import static org.junit.Assert.*;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.io.IOException;
import java.net.ProtocolException;
import java.net.SocketTimeoutException;
import org.junit.Test;

public class McsInboundFrameTest {
    @Test public void consumesOneFrameAtATimeAndErasesPublishOnClose() throws Exception {
        var input = new ByteArrayInputStream(new byte[]{
                0x20, 2, 0, 0, 0x33, 5, 0, 1, 0, 2, 8, (byte) 0xd0, 0});
        try (var frame = McsInboundFrame.read(input, 16)) {
            assertEquals(2, frame.type); assertEquals(0, frame.code); assertNull(frame.publish);
        }
        var frame = McsInboundFrame.read(input, 16);
        assertEquals(3, frame.type);
        assertArrayEquals(new byte[]{8}, frame.publish.payload);
        frame.close();
        assertArrayEquals(new byte[]{0}, frame.publish.payload);
        try (var ping = McsInboundFrame.read(input, 16)) { assertEquals(13, ping.type); }
        assertEquals(0, input.available());
    }

    @Test public void onlyAnIdleFrameBoundaryCanReturnNull() throws Exception {
        InputStream idle = new InputStream() {
            @Override public int read() throws IOException { throw new SocketTimeoutException(); }
        };
        assertNull(McsInboundFrame.read(idle, 64));
        for (int header : new int[]{0x20, 0x33, 0xd0}) {
            InputStream partial = new InputStream() {
                boolean read;
                @Override public int read() throws IOException {
                    if (read) throw new SocketTimeoutException();
                    read = true; return header;
                }
            };
            assertThrows(SocketTimeoutException.class, () -> McsInboundFrame.read(partial, 64));
        }
    }

    @Test public void skipsUnknownControlFramesUsingTheirDeclaredLength() throws Exception {
        var input = new ByteArrayInputStream(new byte[]{0x50, 5, 1, 2, 3, 4, 5});
        try (var frame = McsInboundFrame.read(input, 64)) {
            assertEquals(5, frame.type);
            assertNull(frame.publish);
        }
        assertEquals(0, input.available());
    }

    @Test public void unknownControlFrameLengthRemainsBounded() {
        var oversized = new ByteArrayInputStream(new byte[]{0x50, (byte) 0x81, 1});
        assertEquals("INBOUND_LENGTH", assertThrows(ProtocolException.class,
                () -> McsInboundFrame.read(oversized, 64)).getMessage());
        var truncated = new ByteArrayInputStream(new byte[]{0x50, 5, 1});
        assertThrows(java.io.EOFException.class, () -> McsInboundFrame.read(truncated, 64));
    }
}
