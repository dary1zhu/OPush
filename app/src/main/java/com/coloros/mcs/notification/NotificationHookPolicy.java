package com.coloros.mcs.notification;

/** The caller's actual UID must own the provider package in the requested Android user. */
final class NotificationHookPolicy {
    private NotificationHookPolicy() {}

    static boolean permits(String provider, String operationPackage, int callingUid,
            int providerUid, int userId) {
        return provider.equals(operationPackage) && callingUid >= 10000
                && callingUid == providerUid && userId >= 0 && callingUid / 100000 == userId;
    }
}
