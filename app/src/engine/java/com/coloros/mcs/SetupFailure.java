package com.coloros.mcs;

import java.util.Set;

record SetupFailure(String stage, String type, String reason, int httpStatus, int serverCode) {
    private static final Set<String> OWNED_CODES = Set.of(
            "ATTEMPT_COUNTER", "ATTEMPT_GUARD", "SESSION_CONFIGURATION",
            "ORDINARY_APP_REQUIRED", "ENROLLMENT_STATE", "INPUT_STATE",
            "NATIVE_FILE", "NATIVE_HASH", "NATIVE_INPUT", "NATIVE_INPUT_FILE", "NATIVE_INPUT_HASH",
            "NATIVE_INPUT_MISSING", "NATIVE_FILE_MODE", "NATIVE_INPUT_SIZE", "NATIVE_INPUT_EMPTY",
            "SESSION_CRYPTO_CHECK", "CONNACK_CHECK", "METADATA_CHECK",
            "SHORT_ROUTE_COUNT", "SHORT_ROUTE_UNAVAILABLE", "RESPONSE", "RESPONSE_SIZE");
    private static final Set<String> SPECIFIC_TYPES = Set.of("UnknownHostException", "SocketTimeoutException",
            "ConnectException", "SSLHandshakeException", "SSLException", "SecurityException");

    static SetupFailure fromException(String stage, Throwable error) {
        String type = "", specific = "", reason = "";
        for (int depth = 0; error != null && depth < 8; depth++, error = error.getCause()) {
            String name = error.getClass().getSimpleName();
            if (name.matches("[A-Za-z_$][A-Za-z0-9_$]{0,95}")) {
                type = name;
                if (specific.isEmpty() && SPECIFIC_TYPES.contains(name)) specific = name;
            }
            String message = error.getMessage();
            if (reason.isEmpty() && message != null && OWNED_CODES.contains(message)) reason = message;
        }
        return new SetupFailure(stage, specific.isEmpty() ? type : specific, reason, 0, Integer.MIN_VALUE);
    }
}
