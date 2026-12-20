package com.coloros.mcs;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;

/** Deliberately stores no SDK-supplied extras or credentials. */
final class ProbeState {
    private static final String PREFS = "poc_state";
    private ProbeState() {}

    static void record(Context context, String transport, int commandType, int callerUid, String action) {
        String safeAction = "com.coloros.mcssdk.action.RECEIVE_SDK_MESSAGE".equals(action)
                || "com.mcs.action.RECEIVE_SDK_MESSAGE".equals(action)
                || "com.heytap.mcs.action.active".equals(action) ? action : "unknown/not in Binder payload";
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString("transport", transport)
                .putInt("command", commandType)
                .putInt("caller_uid", callerUid)
                .putString("action", safeAction)
                .putLong("elapsed_ms", SystemClock.elapsedRealtime())
                .apply();
    }

    static void clear(Context context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply();
    }

    static String summary(Context context) {
        SharedPreferences p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        if (!p.contains("command")) return "No incoming calls yet";
        String via = p.getString("transport", "unknown");
        int uid = p.getInt("caller_uid", -1);
        return "Transport: " + via + "\nCommand type: " + p.getInt("command", -1)
                + "\nAction: " + p.getString("action", "unknown")
                + "\nCaller UID: " + (uid >= 0 ? String.valueOf(uid) : "unavailable via started Service")
                + "\nElapsedRealtime(ms): " + p.getLong("elapsed_ms", 0L)
                + "\nCloud connection: NOT IMPLEMENTED";
    }
}
