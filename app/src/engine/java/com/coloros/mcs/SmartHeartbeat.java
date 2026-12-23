package com.coloros.mcs;

import android.content.Context;
import android.net.Network;
import android.provider.Settings;
import org.json.JSONObject;

final class SmartHeartbeat {
    static final long INITIAL = 300_000, MIN = 150_000, STEP = 10_000, ORDINARY = 285_000;
    static final String STATE = "mcs_heartbeat_v1";
    private final android.content.SharedPreferences preferences;
    private final String key;
    private final boolean intelligent, offScreen;
    private final CnSessionService session;
    private long interval;

    SmartHeartbeat(Context context, Network network, boolean wifi) {
        session = context instanceof CnSessionService service ? service : null;
        preferences = context.getSharedPreferences(STATE, Context.MODE_PRIVATE);
        intelligent = wifi && preferences.getBoolean("heart_beat_intelligent_switch", false);
        offScreen = intelligent && preferences.getBoolean("offScreenHasIntelligentHeartBeatCloudConfigOpened", false);
        int boot = Settings.Global.getInt(context.getContentResolver(), Settings.Global.BOOT_COUNT, -1);
        key = !intelligent || network == null || boot < 0 ? null : boot + ":" + network.getNetworkHandle();
        interval = intelligent ? INITIAL : ORDINARY;
        if (key == null) return;
        try {
            long saved = new JSONObject(preferences.getString(key, "{}")).optLong("interval", INITIAL);
            if (saved >= MIN && saved <= INITIAL && saved % STEP == 0) interval = saved;
        } catch (org.json.JSONException | ClassCastException ignored) { }
    }

    boolean enabled(boolean interactive) {
        return intelligent && (interactive || offScreen) && (session == null || !session.deepSleeping());
    }

    long interval(boolean interactive) {
        return enabled(interactive) ? interval : ORDINARY;
    }

    void timeout(long now) {
        if (!intelligent || interval == MIN || (session != null && session.deepSleeping())) return;
        interval -= STEP;
        if (key == null) return;
        try {
            JSONObject saved = new JSONObject().put("interval", interval).put("used", now);
            var entries = new java.util.ArrayList<>(preferences.getAll().entrySet());
            entries.removeIf(entry -> entry.getKey().equals(key) || !entry.getKey().contains(":"));
            entries.sort(java.util.Comparator.comparingLong(entry -> lastUsed(entry.getValue())));
            var edit = preferences.edit();
            for (int i = 0; i < entries.size() - 19; i++) edit.remove(entries.get(i).getKey());
            edit.putString(key, saved.toString()).apply();
        } catch (org.json.JSONException ignored) { }
    }

    private static long lastUsed(Object value) {
        try { return new JSONObject(String.valueOf(value)).optLong("used", 0); }
        catch (org.json.JSONException ignored) { return 0; }
    }
}
