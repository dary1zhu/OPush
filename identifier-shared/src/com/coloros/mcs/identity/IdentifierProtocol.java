package com.coloros.mcs.identity;

import android.content.Context;
import android.os.Binder;
import android.os.IBinder;
import android.os.Parcel;
import android.os.RemoteException;
import java.util.Arrays;

/** Wire-compatible IStdID/IOpenID transaction 1, with caller ownership validation. */
public final class IdentifierProtocol {
    public static final String STD = "com.oplus.stdid.IStdID";
    public static final String OPEN = "com.heytap.openid.IOpenID";
    public static final String RELAY = "com.coloros.mcs.identity.Relay";
    public interface Resolver { String resolve(int uid, String pkg, String sign, String type) throws RemoteException; }

    public static void requireCaller(Context context, int uid, String pkg) {
        String[] packages = context.getPackageManager().getPackagesForUid(uid);
        if (pkg == null || packages == null || !Arrays.asList(packages).contains(pkg))
            throw new SecurityException("Identifier caller/package mismatch");
    }

    public static IBinder binder(Context context, String descriptor, Resolver resolver) {
        return new Binder() {
            @Override protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) throws RemoteException {
                if (code == INTERFACE_TRANSACTION) { if (reply != null) reply.writeString(descriptor); return true; }
                if (code != 1) return super.onTransact(code, data, reply, flags);
                data.enforceInterface(descriptor);
                String pkg = data.readString(), sign = data.readString(), type = data.readString();
                if (data.dataAvail() != 0 || sign == null || sign.length() > 128 || type == null || type.length() > 16)
                    throw new IllegalArgumentException("Identifier request format");
                int uid = Binder.getCallingUid();
                requireCaller(context, uid, pkg);
                String result = resolver.resolve(uid, pkg, sign, type);
                if (reply != null) { reply.writeNoException(); reply.writeString(result); }
                return true;
            }
        };
    }
}
