package com.coloros.mcs;

import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.PushbackInputStream;
import java.net.ProtocolException;
import java.net.SocketTimeoutException;

/** One bounded incoming frame. An idle boundary differs from an incomplete frame. */
final class McsInboundFrame implements AutoCloseable {
    final int type;
    final int code;
    final McsDownlinkCodec.Publish publish;

    private McsInboundFrame(int type, int code, McsDownlinkCodec.Publish publish) {
        this.type = type;
        this.code = code;
        this.publish = publish;
    }

    static McsInboundFrame read(InputStream input, int maxPayload) throws IOException {
        return read(input, maxPayload, () -> {});
    }

    interface HeaderRead { void ready() throws IOException; }
    static McsInboundFrame read(InputStream input, int maxPayload, HeaderRead headerRead) throws IOException {
        var stream = new PushbackInputStream(input, 1);
        int header;
        try { header = stream.read(); }
        catch (SocketTimeoutException idle) { return null; }
        if (header < 0) throw new EOFException();
        headerRead.ready();
        stream.unread(header);
        int type = header >>> 4;
        return switch (type) {
            case 2 -> new McsInboundFrame(2, McsSessionResponse.connAck(stream), null);
            case 13 -> {
                McsSessionResponse.pingResponse(stream);
                yield new McsInboundFrame(13, 0, null);
            }
            case 3 -> new McsInboundFrame(3, 0, McsDownlinkCodec.readPublish(stream, maxPayload));
            default -> {
                stream.read();
                skipFully(stream, remainingLength(stream, maxPayload));
                yield new McsInboundFrame(type, 0, null);
            }
        };
    }

    private static int remainingLength(InputStream input, int max) throws IOException {
        int value = 0, multiplier = 1;
        for (int i = 0; i < 4; i++) {
            int encoded = input.read();
            if (encoded < 0) throw new EOFException();
            value += (encoded & 0x7f) * multiplier;
            if ((encoded & 0x80) == 0) {
                if (value > max) throw new ProtocolException("INBOUND_LENGTH");
                return value;
            }
            if (i == 3) throw new ProtocolException("INBOUND_REMAINING_LENGTH");
            multiplier *= 128;
        }
        throw new ProtocolException("INBOUND_REMAINING_LENGTH");
    }

    private static void skipFully(InputStream input, int remaining) throws IOException {
        byte[] buffer = new byte[Math.min(512, Math.max(1, remaining))];
        while (remaining > 0) {
            int count = input.read(buffer, 0, Math.min(buffer.length, remaining));
            if (count < 0) throw new EOFException();
            if (count == 0) {
                if (input.read() < 0) throw new EOFException();
                remaining--;
            } else remaining -= count;
        }
    }

    @Override public void close() { if (publish != null) publish.close(); }
}
