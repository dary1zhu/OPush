package com.coloros.mcs;

import android.content.Context;
import android.os.SystemClock;

final class SdkPing {
    private static long lastRequest = -1;
    static synchronized void request(Context c) {
        if (!c.getSharedPreferences("release_service", 0).getBoolean("enabled", true)) return;
        long now = SystemClock.elapsedRealtime();
        if (lastRequest >= 0 && now >= lastRequest && now - lastRequest < 5000) return;
        lastRequest = now;
        ProviderPlatform.ping(c);
    }
}
