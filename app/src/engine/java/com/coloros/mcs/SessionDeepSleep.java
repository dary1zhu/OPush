package com.coloros.mcs;

import android.content.Context;
import android.database.ContentObserver;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import java.time.LocalTime;

final class SessionDeepSleep extends ContentObserver implements AutoCloseable {
    static final String SETTING = "deep_sleep_dis_net_type";
    static final String ENABLED = "isDeepSleepDetectorOpened";
    private final Context context;
    private final Runnable recovered;
    private volatile int state;
    private boolean registered;

    SessionDeepSleep(Context context, Runnable recovered) {
        super(new Handler(Looper.getMainLooper()));
        this.context = context;
        this.recovered = recovered;
    }

    void observe() {
        if (registered || !context.getSharedPreferences(SmartHeartbeat.STATE, 0).getBoolean(ENABLED, false)) return;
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
        } catch (SecurityException | IllegalArgumentException unavailable) {
            return 0;
        }
    }

    static boolean restricted(int value) {
        return value >= 1 && value <= 5;
    }

    boolean active() {
        return restricted(state) && inWindow(LocalTime.now());
    }

    static boolean inWindow(LocalTime time) {
        int minute = time.getHour() * 60 + time.getMinute();
        return minute > 30 && minute < 390;
    }

    @Override public void onChange(boolean selfChange) {
        if (!registered) return;
        int previous = state;
        state = read();
        if (restricted(previous) && !restricted(state)) recovered.run();
    }

    void unlocked() {
        if (state == 4) {
            state = 0;
            recovered.run();
        }
    }

    @Override public void close() {
        if (registered) context.getContentResolver().unregisterContentObserver(this);
        registered = false;
        state = 0;
    }
}
