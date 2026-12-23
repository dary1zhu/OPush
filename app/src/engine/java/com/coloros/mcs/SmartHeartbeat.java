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
    private final boolean wifi;
    private final CnSessionService session;
    private long interval;

    SmartHeartbeat(Context context, Network network, boolean wifi) {
        session = context instanceof CnSessionService service ? service : null;
        preferences = context.getSharedPreferences(STATE, Context.MODE_PRIVATE);
        this.wifi = wifi;
        int boot = Settings.Global.getInt(context.getContentResolver(), Settings.Global.BOOT_COUNT, -1);
        key = !wifi || network == null || boot < 0 ? null : boot + ":" + network.getNetworkHandle();
        interval = INITIAL;
        if (key == null) return;
        try {
            long saved = new JSONObject(preferences.getString(key, "{}")).optLong("interval", INITIAL);
            if (saved >= MIN && saved <= INITIAL && saved % STEP == 0) interval = saved;
        } catch (org.json.JSONException | ClassCastException ignored) { }
    }

    boolean enabled() {
        return wifi && (session == null || !session.deepSleeping());
    }

    long interval() {
        return enabled() ? interval : ORDINARY;
    }

    void timeout(long now) {
        if (!enabled() || interval == MIN) return;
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
