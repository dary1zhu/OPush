package com.coloros.mcs;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public final class ReleaseResumeReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        if (intent == null || !(Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())
                || Intent.ACTION_MY_PACKAGE_REPLACED.equals(intent.getAction()))) return;
        if (context.getSharedPreferences(ReleaseServiceController.STATE, Context.MODE_PRIVATE)
                .getBoolean("enabled", true))
            ServiceEventLog.record(context, Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())
                    ? "AUTO_BOOT" : "AUTO_UPDATE");
        ReleaseServiceController.start(context);
    }
}
