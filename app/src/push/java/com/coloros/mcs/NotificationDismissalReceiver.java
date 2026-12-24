package com.coloros.mcs;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Non-exported immutable PendingIntent endpoint for confirmed user dismissals. */
public final class NotificationDismissalReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        NotificationLedger.enqueueDismissal(context, intent);
    }
}
