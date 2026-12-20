package com.coloros.mcs.identity;

import android.app.Service;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.*;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** Companion APKs forward requests to the main APK, so both protocols share one resettable OAID. */
public abstract class IdentifierService extends Service {
    private volatile IBinder remote;
    private volatile CountDownLatch connected = new CountDownLatch(1);
    private boolean bound;
    private final ServiceConnection connection = new ServiceConnection() {
        @Override public void onServiceConnected(ComponentName name, IBinder binder) { remote = binder; connected.countDown(); }
        @Override public void onServiceDisconnected(ComponentName name) { remote = null; connected = new CountDownLatch(1); }
    };
    protected abstract String descriptor();

    @Override public void onCreate() {
        super.onCreate();
        if (!local()) bound = bindService(new Intent().setComponent(new ComponentName("com.coloros.mcs",
                "com.coloros.mcs.identity.IdentifierRelayService")), connection, BIND_AUTO_CREATE);
    }

    private boolean local() {
        try {
            getPackageManager().getServiceInfo(new ComponentName(this,
                    "com.coloros.mcs.identity.IdentifierRelayService"), 0);
            return true;
        } catch (PackageManager.NameNotFoundException absent) { return false; }
    }

    @Override public IBinder onBind(Intent intent) {
        return IdentifierProtocol.binder(this, descriptor(), (uid, pkg, sign, type) -> {
            if (local()) return IdentifierStore.get(this, uid, pkg, sign, type);
            try {
                if (!connected.await(5, TimeUnit.SECONDS) || remote == null) return "";
                Parcel data = Parcel.obtain(), reply = Parcel.obtain();
                try {
                    data.writeInterfaceToken(IdentifierProtocol.RELAY);
                    data.writeInt(uid); data.writeString(pkg); data.writeString(sign); data.writeString(type);
                    if (!remote.transact(1, data, reply, 0)) return "";
                    reply.readException(); return reply.readString();
                } finally { data.recycle(); reply.recycle(); }
            } catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); return ""; }
        });
    }

    @Override public void onDestroy() { if (bound) unbindService(connection); super.onDestroy(); }
}
