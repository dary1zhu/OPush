package com.coloros.mcs;

/** Disabled, test-only manifest marker; discovery must never start this service. */
public final class SdkDiscoveryTestService extends android.app.Service {
    @Override public android.os.IBinder onBind(android.content.Intent intent) {
        throw new AssertionError("DISCOVERY_MUST_NOT_BIND");
    }
}
