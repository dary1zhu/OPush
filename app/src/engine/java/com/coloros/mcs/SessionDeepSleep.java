package com.coloros.mcs;

import android.content.Context;
import android.database.ContentObserver;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import java.time.LocalDate;
import java.time.LocalTime;

final class SessionDeepSleep extends ContentObserver implements AutoCloseable {
    static final String SETTING = "deep_sleep_dis_net_type";
    static final String STATE = "session_deep_sleep";
    static final int MAX_DAILY_ENTRIES = 10;
    private final Context context;
    private final Runnable recovered;
    private final android.content.SharedPreferences preferences;
    private volatile int state;
    private boolean registered;

    SessionDeepSleep(Context context, Runnable recovered) {
        super(new Handler(Looper.getMainLooper()));
        this.context = context;
        this.recovered = recovered;
        this.preferences = context.getSharedPreferences(STATE, Context.MODE_PRIVATE);
    }

    void observe() {
        if (registered) return;
        try {
            context.getContentResolver().registerContentObserver(Settings.System.getUriFor(SETTING), false, this);
            registered = true;
            state = read();
        } catch (SecurityException | IllegalArgumentException unavailable) {
            state = 0;
        }
    }

    private int read() {
        try {
            return Settings.System.getInt(context.getContentResolver(), SETTING, 0);
        } catch (RuntimeException unavailable) {
            return 0;
        }
    }

    static boolean restricted(int value) {
        return value >= 1 && value <= 5;
    }

    boolean active() {
        return restricted(state) && inWindow(LocalTime.now()) && dailyEntries() <= MAX_DAILY_ENTRIES;
    }

    static boolean inWindow(LocalTime time) {
        int minute = time.getHour() * 60 + time.getMinute();
        return minute > 30 && minute < 390;
    }

    @Override public void onChange(boolean selfChange) {
        if (!registered) return;
        int previous = state;
        int next = read();
        if (previous == next) return;
        state = next;
        boolean reconnect = false;
        if (previous == 4 && next != 4) {
            reconnect = true;
        } else if (previous != 4 && next == 4) {
            reconnect = recordState4Entry();
        } else if (restricted(previous) && !restricted(next)) {
            reconnect = true;
        }
        if (reconnect) recovered.run();
    }

    void unlocked() {
        if (state == 4) {
            state = 0;
            recovered.run();
        }
    }

    private int dailyEntries() {
        String today = LocalDate.now().toString();
        return today.equals(preferences.getString("date", "")) ? preferences.getInt("entries", 0) : 0;
    }

    private boolean recordState4Entry() {
        String today = LocalDate.now().toString();
        int entries = today.equals(preferences.getString("date", "")) ? preferences.getInt("entries", 0) : 0;
        entries++;
        preferences.edit().putString("date", today).putInt("entries", entries).apply();
        return entries <= MAX_DAILY_ENTRIES;
    }

    @Override public void close() {
        if (registered) context.getContentResolver().unregisterContentObserver(this);
        registered = false;
        state = 0;
    }
}
