package com.coloros.mcs;

import android.app.Service;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Binder;
import android.os.Bundle;
import android.os.IBinder;
import android.os.Parcel;
import android.os.Process;
import android.os.RemoteException;

/** Signature-protected, consume-once transfer to our own research UID. No network or disk payloads. */
public final class RegistrationRequestBridge extends Service {
    static final String DESCRIPTOR = "com.coloros.mcs.RegistrationRequestResearch";
    private final Binder binder = new Binder() {
        @Override protected boolean onTransact(int code, Parcel data, Parcel reply, int flags)
                throws RemoteException {
            if (code == INTERFACE_TRANSACTION) { reply.writeString(DESCRIPTOR); return true; }
            if (code != 1) return super.onTransact(code, data, reply, flags);
            data.enforceInterface(DESCRIPTOR);
            int caller = Binder.getCallingUid();
            String[] packages = getPackageManager().getPackagesForUid(caller);
            if (caller != Process.myUid() && (packages == null
                    || !java.util.Arrays.asList(packages).contains("com.coloros.mcs.enrollmentresearch")
                    || getPackageManager().checkSignatures(caller, Process.myUid()) != PackageManager.SIGNATURE_MATCH))
                throw new SecurityException("Research bridge caller rejected");
            Bundle request = SdkRegistrationResearch.take();
            reply.writeNoException();
            reply.writeBundle(request);
            return true;
        }
    };

    @Override public IBinder onBind(Intent intent) { return binder; }
}
