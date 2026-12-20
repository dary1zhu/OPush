package com.coloros.mcs;

import static org.junit.Assert.*;
import java.nio.charset.StandardCharsets;
import java.net.URLDecoder;
import java.util.HashMap;
import java.util.Map;
import org.junit.Test;

public class AppRegistrationFormTest {
    @Test public void refreshesTimestampAndExcludesPreviousSignatureFromDigest() throws Exception {
        Map<String, String> prepared = new HashMap<>();
        prepared.put("app_key", "synthetic"); prepared.put("timestamp", "1"); prepared.put("sign", "previous-signature");
        String encoded = URLDecoder.decode(new String(AppRegistrationForm.encodeForSend(prepared,
                "test-secret", 1000), StandardCharsets.UTF_8), StandardCharsets.UTF_8);
        assertTrue(encoded.contains("timestamp=1000"));
        assertFalse(encoded.contains("previous-signature"));
        String expected = EnrollmentSigner.sign(Map.of("app_key", "synthetic", "timestamp", "1000"), "test-secret");
        assertTrue(encoded.contains("sign=" + expected));
        assertEquals("previous-signature", prepared.get("sign"));
        assertEquals("1", prepared.get("timestamp"));
    }
}
