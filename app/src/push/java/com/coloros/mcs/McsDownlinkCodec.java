package com.coloros.mcs;

import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.net.ProtocolException;
import java.util.Arrays;

/**
 * Bounded codec for the observed MCS PUBLISH/PUBACK wire shapes.
 *
 * The OEM decoder exposes two unsigned-short PUBLISH fields (channelId and
 * messageType) followed by an opaque payload. The payload is returned to the
 * caller for transient processing and is never written to a report here.
 */
final class McsDownlinkCodec {
    private static final int PUBLISH_TYPE = 3;
    // The fixed sample constructs PUBACK with AT_LEAST_ONCE.
    private static final int PUBACK_HEADER = 0x42;
    private static final int PUBLISH_VARIABLE_HEADER_LENGTH = 4;
    private static final int MAX_REMAINING_LENGTH = 268_435_455;

    static final class Publish implements AutoCloseable {
        final int header;
        final int channelId;
        final int messageType;
        final byte[] payload;

        Publish(int header, int channelId, int messageType, byte[] payload) {
            this.header = header;
            this.channelId = channelId;
            this.messageType = messageType;
            this.payload = payload;
        }

        @Override public void close() { Arrays.fill(payload, (byte) 0); }
    }

    private McsDownlinkCodec() {}

    static Publish readPublish(InputStream input, int maxPayloadLength) throws IOException {
        if (input == null || maxPayloadLength < 0 || maxPayloadLength > MAX_REMAINING_LENGTH
                - PUBLISH_VARIABLE_HEADER_LENGTH)
            throw new IllegalArgumentException();
        int header = octet(input);
        if ((header >>> 4) != PUBLISH_TYPE)
            throw new ProtocolException("PUBLISH_TYPE_" + (header >>> 4));
        if ((header & 6) == 6)
            throw new ProtocolException("PUBLISH_HEADER_FLAGS");
        int remaining = remainingLength(input);
        if (remaining < PUBLISH_VARIABLE_HEADER_LENGTH)
            throw new ProtocolException("PUBLISH_LENGTH");
        int payloadLength = remaining - PUBLISH_VARIABLE_HEADER_LENGTH;
        if (payloadLength > maxPayloadLength)
            throw new ProtocolException("PUBLISH_PAYLOAD_LIMIT");
        int channelId = unsignedShort(input);
        int messageType = unsignedShort(input);
        byte[] payload = new byte[payloadLength];
        try {
            readFully(input, payload);
            return new Publish(header, channelId, messageType, payload);
        } catch (IOException | RuntimeException e) {
            Arrays.fill(payload, (byte) 0);
            throw e;
        }
    }

    static byte[] pubAck(int channelId, int messageId) {
        if (channelId < 0 || channelId > 0xffff || messageId < 0) throw new IllegalArgumentException();
        return new byte[]{(byte) PUBACK_HEADER, 6,
                (byte) (channelId >>> 8), (byte) channelId,
                (byte) (messageId >>> 24), (byte) (messageId >>> 16),
                (byte) (messageId >>> 8), (byte) messageId};
    }

    static boolean isCursorRequest(Publish publish) {
        return publish != null && publish.channelId == 1 && publish.messageType == 1
                && publish.payload.length == 0;
    }

    /** The sample suppresses ACK when its fresh in-memory cursor is the -1 sentinel. */
    static byte[] cursorReply(Publish publish, int cursor) {
        if (!isCursorRequest(publish) || cursor == -1) return null;
        return pubAck(1, cursor);
    }

    private static int remainingLength(InputStream input) throws IOException {
        int value = 0;
        int multiplier = 1;
        for (int i = 0; i < 4; i++) {
            int encoded = octet(input);
            value += (encoded & 0x7f) * multiplier;
            if ((encoded & 0x80) == 0) return value;
            if (i == 3) throw new ProtocolException("PUBLISH_REMAINING_LENGTH");
            multiplier *= 128;
        }
        throw new ProtocolException("PUBLISH_REMAINING_LENGTH");
    }

    private static int unsignedShort(InputStream input) throws IOException {
        return (octet(input) << 8) | octet(input);
    }

    private static void readFully(InputStream input, byte[] output) throws IOException {
        int offset = 0;
        while (offset < output.length) {
            int count = input.read(output, offset, output.length - offset);
            if (count < 0) throw new EOFException();
            if (count == 0) {
                int value = input.read();
                if (value < 0) throw new EOFException();
                output[offset++] = (byte) value;
            } else {
                offset += count;
            }
        }
    }

    private static int octet(InputStream input) throws IOException {
        int value = input.read();
        if (value < 0) throw new EOFException();
        return value;
    }
}
