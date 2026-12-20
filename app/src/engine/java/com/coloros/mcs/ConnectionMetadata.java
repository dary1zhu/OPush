package com.coloros.mcs;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/** The supported ConnectionMetaData wire contract; only explicitly supplied fields are emitted. */
final class ConnectionMetadata {
    static byte[] encode(Map<Integer, String> strings, boolean reset, int sleep, int user) {
        if (sleep < 0 || user < 0) throw new IllegalArgumentException();
        var output = new ByteArrayOutputStream();
        for (int field = 1; field <= 22; field++) {
            if (field == 10 || field == 19 || field == 21) {
                varint(output, field << 3);
                varint(output, field == 10 ? reset ? 1 : 0 : field == 19 ? sleep : user);
            } else if (strings.containsKey(field)) {
                String value = strings.get(field);
                if (value == null || !StandardCharsets.UTF_8.newEncoder().canEncode(value))
                    throw new IllegalArgumentException("METADATA_UTF8");
                byte[] text = value.getBytes(StandardCharsets.UTF_8);
                if (text.length > 4096) throw new IllegalArgumentException("METADATA_SIZE");
                varint(output, (field << 3) | 2); varint(output, text.length); output.write(text, 0, text.length);
            }
        }
        if (output.size() > 16000) throw new IllegalArgumentException("METADATA_SIZE");
        return output.toByteArray();
    }
    private static void varint(ByteArrayOutputStream output, int value) {
        while ((value & ~127) != 0) { output.write((value & 127) | 128); value >>>= 7; }
        output.write(value);
    }
}
