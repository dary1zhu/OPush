package com.coloros.mcs;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import java.util.Arrays;
import java.util.HexFormat;
import org.junit.Test;

public class McsConnectFrameTest {
    @Test public void knownWirePackets() {
        assertArrayEquals(HexFormat.of().parseHex("100d00044d5154540400003c000161"),
                McsConnectFrame.encode(60, fields("a"), null));
        assertArrayEquals(HexFormat.of().parseHex(
                "102300044d51545404fe003c00016100016200016300016400016500016600016701020304"),
                McsConnectFrame.encode(60, new String[]{"a", "b", "c", "d", "e", "f", "g"}, 0x01020304));
    }

    @Test public void lengthsCountUtf8Bytes() {
        byte[] frame = McsConnectFrame.encode(0, fields("测"), null);
        assertEquals(15, frame[1]);
        assertArrayEquals(HexFormat.of().parseHex("0003e6b58b"), Arrays.copyOfRange(frame, 12, frame.length));
    }

    @Test public void remainingLengthBoundaries() {
        int[] lengths = {115, 116, 16371, 16372, 65535};
        String[] prefixes = {"7f", "8001", "ff7f", "808001", "8b8004"};
        for (int i = 0; i < lengths.length; i++) {
            byte[] packet = McsConnectFrame.encode(0, fields("x".repeat(lengths[i])), null);
            byte[] prefix = HexFormat.of().parseHex(prefixes[i]);
            assertArrayEquals(prefix, Arrays.copyOfRange(packet, 1, prefix.length + 1));
            assertEquals(12 + lengths[i] + 1 + prefix.length, packet.length);
        }
    }

    @Test public void rejectsUnrepresentableInput() {
        assertThrows(IllegalArgumentException.class, () -> McsConnectFrame.encode(-1, fields("a"), null));
        assertThrows(IllegalArgumentException.class, () -> McsConnectFrame.encode(65536, fields("a"), null));
        assertThrows(IllegalArgumentException.class, () -> McsConnectFrame.encode(0, fields(null), null));
        assertThrows(IllegalArgumentException.class, () -> McsConnectFrame.encode(0, new String[1], null));
        assertThrows(IllegalArgumentException.class, () -> McsConnectFrame.encode(0, fields("x".repeat(65536)), null));
        assertThrows(IllegalArgumentException.class, () -> McsConnectFrame.encode(0, fields("\ud800"), null));
        assertThrows(IllegalArgumentException.class, () -> McsConnectFrame.encode(0, fields("\0"), null));
    }

    private static String[] fields(String client) {
        return new String[]{client, null, null, null, null, null, null};
    }
}
