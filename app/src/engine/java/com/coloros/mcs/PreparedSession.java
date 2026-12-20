package com.coloros.mcs;

import java.util.Arrays;

class PreparedSession implements AutoCloseable {
    final String result;
    final byte[] frame, key;
    PreparedSession(String result, byte[] frame, byte[] key) {
        this.result = result; this.frame = frame; this.key = key;
    }
    @Override public void close() {
        if (frame != null) Arrays.fill(frame, (byte) 0);
        if (key != null) Arrays.fill(key, (byte) 0);
    }
}
