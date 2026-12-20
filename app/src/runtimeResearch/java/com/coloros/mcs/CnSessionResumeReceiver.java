package com.coloros.mcs;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Resumes only a session the user left enabled; enrollment and SDK callbacks are never replayed. */
public final class CnSessionResumeReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        if (intent == null || !(Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())
                || Intent.ACTION_MY_PACKAGE_REPLACED.equals(intent.getAction()))) return;
        var state = context.getSharedPreferences(CnSessionService.STATE, Context.MODE_PRIVATE);
        if (!state.getBoolean("wanted", false)) return;
        state.edit().putString("resume_trigger", intent.getAction()).commit();
        try {
            context.startForegroundService(new Intent(context, CnSessionService.class)
                    .setAction(CnSessionService.RESUME));
        } catch (RuntimeException e) {
            state.edit().putString("phase", "RESTART_BLOCKED").commit();
        }
    }
}
