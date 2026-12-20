package com.coloros.mcs;

/** Bounded exception classification; exception messages are never returned to reports. */
final class SessionFailure {
    static String category(Throwable error) {
        for (int i = 0; error != null && i < 8; i++, error = error.getCause()) {
            if (error instanceof java.io.EOFException) return "PEER_EOF";
            if (error instanceof java.net.SocketTimeoutException) return "READ_TIMEOUT";
            if (error instanceof android.system.ErrnoException errno) {
                if (errno.errno == android.system.OsConstants.ECONNRESET) return "ECONNRESET";
                if (errno.errno == android.system.OsConstants.ECONNABORTED) return "ECONNABORTED";
                if (errno.errno == android.system.OsConstants.ENETUNREACH) return "ENETUNREACH";
                if (errno.errno == android.system.OsConstants.ETIMEDOUT) return "ETIMEDOUT";
                if (errno.errno == android.system.OsConstants.EPIPE) return "EPIPE";
                return "OTHER_ERRNO";
            }
            String text = error.getMessage();
            if (error instanceof java.net.SocketException && text != null) {
                if (text.contains("ECONNRESET") || text.equals("Connection reset")
                        || text.equals("Connection reset by peer")) return "ECONNRESET";
                if (text.contains("ECONNABORTED")) return "ECONNABORTED";
            }
        }
        return "UNCLASSIFIED";
    }
}
