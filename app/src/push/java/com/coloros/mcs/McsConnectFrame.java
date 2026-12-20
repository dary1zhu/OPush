package com.coloros.mcs;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

/** Independent MCS CONNECT serialization; no keys, native calls, sockets or runtime state. */
final class McsConnectFrame {
    private McsConnectFrame() {}

    // Fields: client ID, username, password, API key, API secret, envelope, metadata.
    // Null optional fields omit their flags; empty strings remain present.
    // shortcut: only the observed MQTT 3.1.1 MCS dialect, extend after a version-specific test.
    static byte[] encode(int keepAlive, String[] fields, Integer maxMessageId) {
        if (keepAlive < 0 || keepAlive > 65535 || fields == null || fields.length != 7
                || fields[0] == null) throw new IllegalArgumentException();
        byte[][] strings = new byte[7][];
        int flags = maxMessageId == null ? 0 : 2;
        for (int i = 0; i < fields.length; i++) {
            if (fields[i] == null) continue;
            if (!StandardCharsets.UTF_8.newEncoder().canEncode(fields[i])
                    || fields[i].indexOf('\0') >= 0) throw new IllegalArgumentException();
            strings[i] = fields[i].getBytes(StandardCharsets.UTF_8);
            if (strings[i].length > 65535) throw new IllegalArgumentException();
            if (i > 0) flags |= 1 << (8 - i);
        }
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        body.write(0); body.write(4);
        body.write('M'); body.write('Q'); body.write('T'); body.write('T');
        body.write(4); body.write(flags);
        body.write(keepAlive >>> 8); body.write(keepAlive);
        for (byte[] string : strings) {
            if (string == null) continue;
            body.write(string.length >>> 8); body.write(string.length);
            body.write(string, 0, string.length);
        }
        if (maxMessageId != null) {
            for (int shift = 24; shift >= 0; shift -= 8) body.write(maxMessageId >>> shift);
        }
        ByteArrayOutputStream frame = new ByteArrayOutputStream();
        frame.write(0x10);
        int remaining = body.size();
        do {
            int digit = remaining & 127;
            remaining >>>= 7;
            frame.write(digit | (remaining == 0 ? 0 : 128));
        } while (remaining != 0);
        byte[] bytes = body.toByteArray();
        frame.write(bytes, 0, bytes.length);
        return frame.toByteArray();
    }
}
