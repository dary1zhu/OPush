package com.coloros.mcs.identity;

import android.app.Service;
import android.content.Intent;
import android.os.*;

/** Only same-signed companion packages may forward an already validated original caller UID. */
public final class IdentifierRelayService extends Service {
    private final Binder binder = new Binder() {
        @Override protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) throws RemoteException {
            if (code == INTERFACE_TRANSACTION) { if (reply != null) reply.writeString(IdentifierProtocol.RELAY); return true; }
            if (code != 1) return super.onTransact(code, data, reply, flags);
            data.enforceInterface(IdentifierProtocol.RELAY);
            if (getPackageManager().checkSignatures(Binder.getCallingUid(), android.os.Process.myUid())
                    != android.content.pm.PackageManager.SIGNATURE_MATCH) throw new SecurityException("Identifier relay rejected");
            int uid = data.readInt();
            String pkg = data.readString(), sign = data.readString(), type = data.readString();
            if (data.dataAvail() != 0 || sign == null || sign.length() > 128 || type == null || type.length() > 16)
                throw new IllegalArgumentException("Identifier relay format");
            String value = IdentifierStore.get(IdentifierRelayService.this, uid, pkg, sign, type);
            if (reply != null) { reply.writeNoException(); reply.writeString(value); }
            return true;
        }
    };
    @Override public IBinder onBind(Intent intent) { return binder; }
}
