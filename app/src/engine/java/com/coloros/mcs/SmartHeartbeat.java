package com.coloros.mcs;

import android.content.Context;
import android.net.Network;
import android.provider.Settings;
import org.json.JSONObject;

/** Owned adaptive timing policy using the OnePush default thresholds; independent of its wire protocol. */
final class SmartHeartbeat {
    static final long MIN = 220_000, ACTIVE_MAX = 265_000, MAX = 580_000;
    static final long EXPIRES = 7L * 24 * 60 * 60 * 1000;
    static final String STATE = "smart_heartbeat_v1";
    long interval = MIN, modified;
    int successes, failures, warmup;
    boolean stable;

    long interval(boolean interactive, long now) {
        if (stable && now >= modified && now - modified > EXPIRES && !interactive && interval < MAX) {
            interval = Math.min(MAX, interval + 45_000);
            successes = failures = 0;
            stable = false;
        }
        return warmup < 3 ? MIN : Math.min(interval, interactive ? ACTIVE_MAX : MAX);
    }

    void success(long testedInterval, boolean interactive, long now) {
        if (testedInterval == interval) failures = 0;
        if (++warmup <= 3 || stable || testedInterval != interval) return;
        if (++successes < 5) return;
        successes = 0;
        if (interval >= MAX) {
            stable = true;
            modified = now;
        } else {
            interval = Math.min(MAX, interval + (interactive ? 30_000 : 45_000));
        }
    }

    void timeout(long testedInterval, long now) {
        successes = 0;
        if (testedInterval < MIN || testedInterval > interval || ++failures < 2) return;
        failures = 0;
        if (stable || testedInterval != interval) {
            interval = MIN;
            stable = false;
        } else {
            interval = Math.max(MIN, interval - 65_000);
            stable = interval > MIN;
        }
        modified = now;
    }

    static final class History {
        private final android.content.SharedPreferences preferences;
        private final String key;
        final SmartHeartbeat policy = new SmartHeartbeat();

        History(Context context, Network network) {
            preferences = context.getSharedPreferences(STATE, Context.MODE_PRIVATE);
            // Network handles are scoped to a boot: never apply one Wi-Fi network's result to another.
            int boot = Settings.Global.getInt(context.getContentResolver(), Settings.Global.BOOT_COUNT, -1);
            key = network == null || boot < 0 ? null : boot + ":" + network.getNetworkHandle();
            if (key == null) return;
            try {
                JSONObject saved = new JSONObject(preferences.getString(key, "{}"));
                long value = saved.optLong("interval", MIN);
                policy.interval = value >= MIN && value <= MAX ? value : MIN;
                policy.modified = Math.max(0, saved.optLong("modified", 0));
                policy.stable = saved.optBoolean("stable", false);
                policy.failures = Math.max(0, Math.min(1, saved.optInt("failures", 0)));
                policy.successes = Math.max(0, Math.min(4, saved.optInt("successes", 0)));
            } catch (org.json.JSONException | ClassCastException ignored) {
                // Corrupt history must not prevent a new connection.
            }
        }

        void save(long now) {
            if (key == null) return;
            try {
                JSONObject saved = new JSONObject().put("interval", policy.interval)
                        .put("modified", policy.modified).put("stable", policy.stable)
                        .put("failures", policy.failures).put("successes", policy.successes).put("used", now);
                var entries = new java.util.ArrayList<>(preferences.getAll().entrySet());
                entries.removeIf(entry -> entry.getKey().equals(key));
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
}
