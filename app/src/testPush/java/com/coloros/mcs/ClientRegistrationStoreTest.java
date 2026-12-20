package com.coloros.mcs;

import static org.junit.Assert.*;
import android.content.Context;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.RobolectricTestRunner;

@RunWith(RobolectricTestRunner.class)
public class ClientRegistrationStoreTest {
    @Test public void partitionsStateByClientPackageWithoutAllowlisting() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        assertNotEquals(ClientRegistrationStore.key("com.example.one"),
                ClientRegistrationStore.key("com.example.two"));
        ClientRegistrationStore.state(context, "com.example.one").edit()
                .putString("result", "APP_REGISTRATION_ACCEPTED")
                .putString("registration_id", "one-registration-id").commit();
        assertTrue(ClientRegistrationStore.accepted(context, "com.example.one"));
        assertEquals("one-registration-id", ClientRegistrationStore.registrationId(context,
                "com.example.one"));
        assertFalse(ClientRegistrationStore.accepted(context, "com.example.two"));
    }

    @Test public void rejectsMalformedPackageNames() {
        assertThrows(IllegalArgumentException.class, () -> ClientRegistrationStore.key("bad package"));
        assertThrows(IllegalArgumentException.class, () -> ClientRegistrationStore.key("single"));
    }
}
