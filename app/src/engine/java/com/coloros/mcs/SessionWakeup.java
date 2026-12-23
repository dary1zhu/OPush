package com.coloros.mcs;

import android.app.AlarmManager;
import android.content.Context;
import android.os.Build;
import android.os.PowerManager;

final class SessionWakeup implements AutoCloseable {
    private static final String TAG = "OPush:session";
    private final Context context;
    private final AlarmManager alarms;
    private final PowerManager.WakeLock lock;
    private final Object signal;
    private AlarmManager.OnAlarmListener pending;
    private long deadline;
    private boolean precise;

    SessionWakeup(Context context, Object signal) {
        this.context = context;
        this.signal = signal;
        alarms = context.getSystemService(AlarmManager.class);
        lock = context.getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, TAG);
        lock.setReferenceCounted(false);
    }

    synchronized void schedule(long until) {
        schedule(until, true);
    }

    synchronized void schedule(long until, boolean exact) {
        if (deadline == until && precise == exact) return;
        cancel();
        deadline = until;
        precise = exact;
        pending = new AlarmManager.OnAlarmListener() {
            @Override public void onAlarm() { fire(this); }
        };
        try {
            if (!exact) {
                alarms.setWindow(AlarmManager.ELAPSED_REALTIME_WAKEUP, until, 10_000, TAG, pending, null);
            } else if (Build.VERSION.SDK_INT >= 37) {
                alarms.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, until,
                        TAG, context.getMainExecutor(), pending);
            } else {
                alarms.setExact(AlarmManager.ELAPSED_REALTIME_WAKEUP, until, TAG, pending, null);
            }
        } catch (SecurityException denied) {
            alarms.set(AlarmManager.ELAPSED_REALTIME_WAKEUP, until, TAG, pending, null);
        }
    }

    private void fire(AlarmManager.OnAlarmListener alarm) {
        synchronized (this) {
            if (pending != alarm) return;
            pending = null;
            lock.acquire(3_000);
        }
        if (signal != null) {
            synchronized (signal) { signal.notifyAll(); }
        }
    }

    synchronized void hold(long timeout) {
        cancel();
        lock.acquire(timeout);
    }

    synchronized void cancel() {
        if (pending != null) alarms.cancel(pending);
        pending = null;
        deadline = 0;
    }

    synchronized void release() {
        if (lock.isHeld()) lock.release();
    }

    @Override public synchronized void close() {
        cancel();
        release();
    }
}
