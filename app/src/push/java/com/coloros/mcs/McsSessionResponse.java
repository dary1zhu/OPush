package com.coloros.mcs;

import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.net.ProtocolException;

/** Only the observed short CONNACK/PINGRESP shapes; never buffers message bodies. */
final class McsSessionResponse {
    static final class Refused extends ProtocolException {
        final int code;
        Refused(int code) { super("PING_REPEATED_CONNACK_REFUSED"); this.code = code; }
        Refused(int code, String category) { super(category); this.code = code; }
    }
    static int connAck(InputStream input) throws IOException {
        requireHeader(input, 2, "CONNACK");
        return connAckBody(input);
    }

    private static int connAckBody(InputStream input) throws IOException {
        require(input, 2, "CONNACK_LENGTH");
        // Original decoding masks session-present to bit 0; this probe does not consume that flag.
        octet(input);
        int code = octet(input);
        // MCS 5.36.4 also defines busy/repeated-connection/lost-identifier refusal codes.
        if (code > 5 && code != 101 && code != 102 && code != 103)
            throw new ProtocolException("CONNACK_CODE");
        return code;
    }

    static void pingResponse(InputStream input) throws IOException {
        requireHeader(input, 13, "PINGRESP");
        require(input, 0, "PINGRESP_LENGTH");
    }

    static int awaitPingResponse(InputStream input) throws IOException {
        int repeated = 0;
        while (true) {
            int header = octet(input);
            if (header >>> 4 == 13) {
                requireHeaderFlags(header, "PINGRESP");
                require(input, 0, "PINGRESP_LENGTH");
                return repeated;
            }
            if (header >>> 4 != 2) throw new ProtocolException("PINGRESP_TYPE_" + (header >>> 4));
            requireHeaderFlags(header, "CONNACK");
            int code = connAckBody(input);
            if (code != 0) throw new Refused(code);
            if (++repeated == 4) throw new ProtocolException("PING_CONTROL_LIMIT");
        }
    }

    static int awaitConnAckQuiet(InputStream input) throws IOException {
        for (int repeated = 0; repeated < 4; repeated++) {
            int header;
            // Only an idle frame boundary counts as quiet; a truncated frame remains an error.
            try { header = octet(input); }
            catch (java.net.SocketTimeoutException quiet) { return repeated; }
            if (header >>> 4 != 2) throw new ProtocolException("CONNACK_TYPE_" + (header >>> 4));
            requireHeaderFlags(header, "CONNACK");
            int code = connAckBody(input);
            if (code != 0) throw new Refused(code, "SETTLE_CONNACK_REFUSED");
        }
        throw new ProtocolException("SETTLE_CONTROL_LIMIT");
    }

    private static void require(InputStream input, int expected, String category) throws IOException {
        if (octet(input) != expected) throw new ProtocolException(category);
    }

    private static void requireHeader(InputStream input, int type, String category) throws IOException {
        int header = octet(input);
        if (header >>> 4 != type) throw new ProtocolException(category + "_TYPE_" + (header >>> 4));
        requireHeaderFlags(header, category);
    }

    private static void requireHeaderFlags(int header, String category) throws ProtocolException {
        // The original decoder rejects QoS=3, then normalizes unused control-header flags.
        if ((header & 6) == 6) throw new ProtocolException(category + "_HEADER_FLAGS");
    }

    private static int octet(InputStream input) throws IOException {
        int value = input.read();
        if (value < 0) throw new EOFException();
        return value;
    }
}
