package com.coloros.mcs;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.ResolveInfo;
import android.os.IBinder;
import android.os.Looper;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/** A bounded registration attempt; never changes the target's battery policy. */
final class RegistrationCallbackDelivery {
    static final long BIND_TIMEOUT_MS = 3000;

    private RegistrationCallbackDelivery() {}

    // Called on the registration worker so service callbacks can run on the main thread.
    static ComponentName start(Context context, Intent encoded) throws InterruptedException {
        try {
            return context.startService(encoded);
        } catch (IllegalStateException backgroundDenied) {
            if (Looper.myLooper() == Looper.getMainLooper()) throw backgroundDenied;
        }
        Intent binding = encoded.cloneFilter();
        if (binding.getComponent() == null) {
            ResolveInfo resolved = context.getPackageManager().resolveService(binding, 0);
            if (resolved == null || resolved.serviceInfo == null
                    || !resolved.serviceInfo.packageName.equals(encoded.getPackage()))
                throw new IllegalStateException("Callback service unavailable");
            binding.setComponent(new ComponentName(resolved.serviceInfo.packageName,
                    resolved.serviceInfo.name));
        }
        CountDownLatch ready = new CountDownLatch(1);
        AtomicBoolean connected = new AtomicBoolean();
        ServiceConnection connection = new ServiceConnection() {
            private void ready() {
                connected.set(true);
                ready.countDown();
            }
            @Override public void onServiceConnected(ComponentName name, IBinder binder) { ready(); }
            // HeyTap SDK callback services return null from onBind. Binding only
            // makes the target active; onStartCommand still receives the result.
            @Override public void onNullBinding(ComponentName name) { ready(); }
            @Override public void onServiceDisconnected(ComponentName name) {
                connected.set(false);
                ready.countDown();
            }
            @Override public void onBindingDied(ComponentName name) { onServiceDisconnected(name); }
        };
        try {
            if (!context.bindService(binding, connection, Context.BIND_AUTO_CREATE)
                    || !ready.await(BIND_TIMEOUT_MS, TimeUnit.MILLISECONDS) || !connected.get())
                throw new IllegalStateException("Callback binding unavailable");
            return context.startService(encoded);
        } finally {
            try { context.unbindService(connection); }
            catch (IllegalArgumentException alreadyReleased) { }
        }
    }
}
