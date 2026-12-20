package com.coloros.mcs;

import static org.junit.Assert.*;
import org.junit.Test;

public class SessionFailureTest {
    @Test public void classifiesWrappedResetAndTimeoutWithoutReturningPrivateText() {
        assertEquals("ECONNRESET", SessionFailure.category(new RuntimeException(
                new java.net.SocketException("recvfrom failed: ECONNRESET (Connection reset by peer)"))));
        assertEquals("READ_TIMEOUT", SessionFailure.category(new java.net.SocketTimeoutException()));
        assertEquals("PEER_EOF", SessionFailure.category(new java.io.EOFException()));
        assertEquals("UNCLASSIFIED", SessionFailure.category(new Exception("private data")));
    }
}
