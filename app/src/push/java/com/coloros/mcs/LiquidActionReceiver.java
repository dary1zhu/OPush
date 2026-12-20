package com.coloros.mcs;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public final class LiquidActionReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        try { LiquidTasks.action(context, intent); }
        catch (Exception denied) { ServiceEventLog.record(context, "LIQUID_ACTION_UNAVAILABLE"); }
    }
}
