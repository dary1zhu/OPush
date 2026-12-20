package com.coloros.mcs;

import java.net.ProtocolException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Independent bounded decoder for IPushMessageList.
 * Ordinary PushMessage items are decoded; other oneof variants are counted and skipped so one
 * unknown item cannot prevent the rest of the batch from being acknowledged.
 */
final class McsPushEnvelope implements AutoCloseable {
    static final int MAX_BYTES = 65536;
    static final int MAX_MESSAGES = 128;
    final List<Push> messages = new ArrayList<>();
    final java.util.TreeSet<String> skippedVariants = new java.util.TreeSet<>();
    int skippedItems;

    static final class Push implements AutoCloseable {
        int sequence;
        boolean hasSequence;
        long supportMcsVersion;
        boolean hasSupportMcsVersion;
        String messageId = "", taskId = "", type = "";
        byte[] content = new byte[0];
        @Override public void close() {
            Arrays.fill(content, (byte) 0);
            messageId = taskId = type = "";
        }
    }

    static McsPushEnvelope decode(byte[] input) throws ProtocolException {
        var envelope = new McsPushEnvelope();
        try {
            var list = new Reader(input);
            int items = 0;
            while (list.next()) {
                if (list.field() != 1) { list.skip(); continue; }
                if (++items > MAX_MESSAGES) throw invalid("MESSAGE_LIMIT");
                var item = list.child();
                Push push = null;
                int variant = 0;
                try {
                    while (item.next()) {
                        int field = item.field();
                        if (field == 3) {
                            if (push != null || variant != 0) throw invalid("DUPLICATE_PUSH");
                            push = parsePush(item.child());
                        } else if (field == 1 || field == 2 || field == 4) {
                            if (variant != 0 || push != null) throw invalid("DUPLICATE_PUSH");
                            variant = field;
                            item.skip();
                        } else item.skip();
                    }
                    if (push != null) {
                        envelope.messages.add(push);
                        push = null;
                    } else {
                        envelope.skippedItems++;
                        envelope.skippedVariants.add(variantName(variant));
                    }
                } finally { if (push != null) push.close(); }
            }
            return envelope;
        } catch (ProtocolException | RuntimeException e) {
            envelope.close();
            throw e;
        }
    }

    private static Push parsePush(Reader input) throws ProtocolException {
        var push = new Push();
        int seen = 0;
        try {
            while (input.next()) {
                int field = input.field();
                if (field >= 1 && field <= 5 || field == 9) {
                    if ((seen & (1 << field)) != 0) throw invalid("DUPLICATE_FIELD");
                    seen |= 1 << field;
                }
                switch (field) {
                    case 1 -> {
                        long value = input.number();
                        if (value < 0 || value > Integer.MAX_VALUE) throw invalid("SEQUENCE_RANGE");
                        push.sequence = (int) value;
                        push.hasSequence = true;
                    }
                    case 2 -> push.messageId = input.text();
                    case 3 -> push.taskId = input.text();
                    case 4 -> push.type = input.text();
                    case 5 -> push.content = input.bytes();
                    case 9 -> {
                        push.supportMcsVersion = input.number();
                        push.hasSupportMcsVersion = true;
                    }
                    default -> input.skip();
                }
            }
            if ((seen & 50) != 50) throw invalid("REQUIRED_FIELD");
            return push;
        } catch (ProtocolException | RuntimeException e) {
            push.close();
            throw e;
        }
    }

    @Override public void close() {
        for (Push push : messages) push.close();
        messages.clear();
    }

    private static ProtocolException invalid(String category) {
        return new ProtocolException("PUSH_PROTO_" + category);
    }

    private static String variantName(int field) {
        return switch (field) {
            case 1 -> "BROADCAST_NOTIFICATION";
            case 2 -> "BROADCAST_PUSH";
            case 4 -> "INSTANT_PUSH";
            default -> "EMPTY";
        };
    }

    /** Views share a bounded caller-owned array; only selected content bytes are copied. */
    static final class Reader {
        private final byte[] input;
        private final int end;
        private int at, tag, fields;
        private boolean pending;

        Reader(byte[] input) {
            if (input == null || input.length > MAX_BYTES) throw new IllegalArgumentException();
            this.input = input; this.end = input.length;
        }

        private Reader(byte[] input, int at, int end) {
            this.input = input; this.at = at; this.end = end;
        }

        boolean next() throws ProtocolException {
            if (pending) throw invalid("UNCONSUMED_FIELD");
            if (at == end) return false;
            if (++fields > 1024) throw invalid("FIELD_LIMIT");
            long value = varint();
            if (value < 0 || value > 0xffffffffL || (value >>> 3) == 0)
                throw invalid("TAG");
            tag = (int) value;
            pending = true;
            return true;
        }

        int field() { return tag >>> 3; }

        long number() throws ProtocolException {
            require(0);
            return varint();
        }

        Reader child() throws ProtocolException {
            require(2);
            int size = length();
            var child = new Reader(input, at, at + size);
            at += size;
            return child;
        }

        byte[] bytes() throws ProtocolException {
            Reader value = child();
            return Arrays.copyOfRange(input, value.at, value.end);
        }

        String text() throws ProtocolException {
            Reader value = child();
            try {
                return StandardCharsets.UTF_8.newDecoder()
                        .decode(ByteBuffer.wrap(input, value.at, value.end - value.at)).toString();
            } catch (CharacterCodingException e) { throw invalid("UTF8"); }
        }

        void skip() throws ProtocolException {
            int wire = tag & 7;
            require(wire);
            switch (wire) {
                case 0 -> varint();
                case 1 -> advance(8);
                case 2 -> advance(length());
                case 5 -> advance(4);
                // Deprecated protobuf groups are outside the supported schema.
                default -> throw invalid("WIRE_TYPE");
            }
        }

        private void require(int wire) throws ProtocolException {
            if (!pending || (tag & 7) != wire) throw invalid("WIRE_TYPE");
            pending = false;
        }

        private int length() throws ProtocolException {
            long size = varint();
            if (size < 0 || size > end - at) throw invalid("LENGTH");
            return (int) size;
        }

        private void advance(int size) throws ProtocolException {
            if (size > end - at) throw invalid("TRUNCATED");
            at += size;
        }

        private long varint() throws ProtocolException {
            long value = 0;
            for (int i = 0; i < 10; i++) {
                if (at == end) throw invalid("TRUNCATED");
                int octet = input[at++] & 255;
                if (i == 9 && (octet & 254) != 0) throw invalid("VARINT_OVERFLOW");
                value |= (long) (octet & 127) << (7 * i);
                if ((octet & 128) == 0) return value;
            }
            throw invalid("VARINT_OVERFLOW");
        }
    }
}
