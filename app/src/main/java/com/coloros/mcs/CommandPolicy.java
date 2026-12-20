package com.coloros.mcs;

/** Only the public command integer is retained; no request is authorized here. */
final class CommandPolicy {
    static final int ENGINE_MISSING = 1001;

    private CommandPolicy() {}

    static int parse(Object value) {
        if (!(value instanceof Integer)) {
            throw new IllegalArgumentException("Missing or invalid integer command");
        }
        return (Integer) value;
    }
}
