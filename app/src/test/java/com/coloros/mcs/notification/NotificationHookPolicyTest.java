package com.coloros.mcs.notification;

import static org.junit.Assert.*;
import org.junit.Test;

public class NotificationHookPolicyTest {
    private static final String PROVIDER = "com.coloros.mcs";

    @Test public void providerUidAndOperationPackageMustBothMatch() {
        assertTrue(NotificationHookPolicy.permits(PROVIDER, PROVIDER, 12345, 12345, 0));
        assertFalse(NotificationHookPolicy.permits(PROVIDER, PROVIDER, 12346, 12345, 0));
        assertFalse(NotificationHookPolicy.permits(PROVIDER, "android", 12345, 12345, 0));
        assertFalse(NotificationHookPolicy.permits(PROVIDER, null, 12345, 12345, 0));
    }

    @Test public void providerCannotActAcrossAndroidUsers() {
        assertTrue(NotificationHookPolicy.permits(PROVIDER, PROVIDER, 1012345, 1012345, 10));
        assertFalse(NotificationHookPolicy.permits(PROVIDER, PROVIDER, 1012345, 1012345, 0));
        assertFalse(NotificationHookPolicy.permits(PROVIDER, PROVIDER, 12345, 12345, 10));
        assertFalse(NotificationHookPolicy.permits(PROVIDER, PROVIDER, 12345, 12345, -1));
    }

    @Test public void systemAndMissingProviderUidsDoNotGainAccess() {
        assertFalse(NotificationHookPolicy.permits(PROVIDER, PROVIDER, 1000, 1000, 0));
        assertFalse(NotificationHookPolicy.permits(PROVIDER, PROVIDER, 12345, -1, 0));
    }
}
