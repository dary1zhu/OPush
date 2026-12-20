package com.coloros.mcs;

import static org.junit.Assert.assertEquals;
import java.util.Collections;
import org.junit.Test;

public class EnrollmentSignerTest {
    @Test public void matchesRfc1321DigestForSyntheticInput() throws Exception {
        // Empty fields leave the synthetic input "abc": RFC 1321 MD5 test vector.
        assertEquals("900150983cd24fb0d6963f7d28e17f72",
                EnrollmentSigner.sign(Collections.emptyMap(), "abc"));
    }
}
