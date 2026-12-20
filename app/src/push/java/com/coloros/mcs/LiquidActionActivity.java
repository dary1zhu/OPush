package com.coloros.mcs;

/** Activity PendingIntent avoids Android's notification trampoline restriction. */
public final class LiquidActionActivity extends android.app.Activity {
    @Override public void onCreate(android.os.Bundle state) {
        super.onCreate(state);
        try { LiquidTasks.action(this, getIntent()); }
        catch (Exception failure) { ServiceEventLog.record(this, "LIQUID_ACTION_UNAVAILABLE"); }
        finally { finish(); }
    }
}
