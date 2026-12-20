package com.coloros.mcs;

import static org.junit.Assert.*;
import org.junit.Test;

public class EnrollmentSampleTest {
    @Test public void pinsEachAuditedApkToItsOwnEntrypoints() {
        EnrollmentSample old = EnrollmentSample.forSha256(RuntimeInputsProbeActivity.APK_SHA);
        assertEquals("5.33.6", old.version);
        assertEquals("lb.a", old.builderClass);
        assertEquals("fb.c", old.cacheClass);
        EnrollmentSample current = EnrollmentSample.forSha256(
                "0afd85622d57744f442a5980c353812df0a3d77a852b0fb5526407c0ded65646");
        assertEquals("5.36.4", current.version);
        assertEquals("ic.a", current.builderClass);
        assertEquals("cc.c", current.cacheClass);
    }

    @Test public void refusesVersionLabelsAndUnrecognizedDigests() {
        for (String input : new String[]{null, "", "5.36.4", RuntimeInputsProbeActivity.APK_SHA + "0",
                "1afd85622d57744f442a5980c353812df0a3d77a852b0fb5526407c0ded65646"}) {
            assertThrows(IllegalArgumentException.class, () -> EnrollmentSample.forSha256(input));
        }
    }
}
