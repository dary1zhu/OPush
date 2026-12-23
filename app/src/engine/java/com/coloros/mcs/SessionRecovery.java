package com.coloros.mcs;

import android.net.NetworkCapabilities;

final class SessionRecovery {
    enum Reason { FAILURE, NETWORK, TRANSPORT, SCREEN, RESUME }

    private long lastStart = -1;
    private int frequentStarts;
    private int quickFailures;
    private long deadline = Long.MAX_VALUE;

    static int transport(NetworkCapabilities caps) {
        if (caps == null) return -1;
        for (int type : new int[]{NetworkCapabilities.TRANSPORT_VPN, NetworkCapabilities.TRANSPORT_WIFI,
                NetworkCapabilities.TRANSPORT_CELLULAR, NetworkCapabilities.TRANSPORT_ETHERNET,
                NetworkCapabilities.TRANSPORT_BLUETOOTH}) {
            if (caps.hasTransport(type)) return type;
        }
        return -1;
    }

    static Reason change(int previous, int current) {
        return previous >= 0 && current >= 0 && previous != current ? Reason.TRANSPORT : Reason.NETWORK;
    }

    void started(long now) {
        if (lastStart < 0 || now - lastStart > 120_000) {
            frequentStarts = 0;
            quickFailures = 0;
        } else {
            frequentStarts++;
        }
        lastStart = now;
        deadline = Long.MAX_VALUE;
    }

    static long batteryDelay(boolean charging, int percent) {
        if (charging || percent < 0 || percent > 20) return 0;
        return percent <= 10 ? 600_000 : 300_000;
    }

    long request(long now, Reason reason, long batteryDelay, boolean validated, boolean deepSleep) {
        boolean priority = reason == Reason.TRANSPORT || reason == Reason.SCREEN;
        long delay = batteryDelay;
        if (delay == 0) {
            if (deepSleep) {
                if (!priority) delay = 285_000;
            } else if (frequentStarts > 3) {
                delay = 180_000;
            } else if (reason == Reason.NETWORK && deadline != Long.MAX_VALUE) {
                return deadline;
            } else if (reason == Reason.FAILURE && lastStart >= 0 && now - lastStart < 60_000) {
                if (++quickFailures >= 4) {
                    quickFailures = 0;
                    delay = validated ? 60_000 : 285_000;
                }
            }
        }
        deadline = Math.min(deadline, now + delay);
        return deadline;
    }

}
