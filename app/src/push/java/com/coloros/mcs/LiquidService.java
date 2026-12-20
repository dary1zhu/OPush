package com.coloros.mcs;

import android.app.Service;
import android.content.Intent;
import android.os.Binder;
import android.os.IBinder;
import android.os.Parcel;
import android.os.RemoteException;

/** Owned implementation of the SDK 3.7 download Binder wire contract. */
public final class LiquidService extends Service {
    static final String DESCRIPTOR = "com.heytap.mcs.liquid.service.download.ILiquidApiService";
    private final Binder binder = new Binder() {
        @Override protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) throws RemoteException {
            if (code == INTERFACE_TRANSACTION) { reply.writeString(DESCRIPTOR); return true; }
            if (code != 1 && code != 2) return super.onTransact(code, data, reply, flags);
            data.enforceInterface(DESCRIPTOR);
            if (data.dataAvail() > 196608) throw new IllegalArgumentException("LIQUID_SIZE");
            String app = data.readString(); int uid = Binder.getCallingUid();
            try {
                if (getPackageManager().getApplicationInfo(app, 0).uid != uid) throw new SecurityException("LIQUID_CALLER");
                if (code == 2) {
                    if (data.dataAvail() != 0) throw new IllegalArgumentException("TRAILING_DATA");
                    long identity = Binder.clearCallingIdentity();
                    try { reply.writeNoException(); reply.writeStringList(LiquidTasks.query(LiquidService.this, app)); }
                    finally { Binder.restoreCallingIdentity(identity); }
                } else {
                    int loading = data.readInt(); String target = data.readString(), trace = data.readString();
                    data.readString(); // The provider does not use or persist the OEM authorization token.
                    int status = data.readInt(); String description = data.readString();
                    LiquidTasks.Action action = LiquidTasks.Action.read(data), manager = LiquidTasks.Action.read(data);
                    int percent = data.readInt(); IBinder callback = data.readStrongBinder();
                    if (data.dataAvail() != 0) throw new IllegalArgumentException("TRAILING_DATA");
                    long identity = Binder.clearCallingIdentity();
                    try { LiquidTasks.update(LiquidService.this, app, loading, target, trace, status, description, action, manager, percent, callback); }
                    finally { Binder.restoreCallingIdentity(identity); }
                    reply.writeNoException();
                }
                return true;
            } catch (SecurityException denied) { throw denied; }
            catch (Exception invalid) { throw new IllegalArgumentException("LIQUID_REQUEST_INVALID"); }
        }
    };
    @Override public IBinder onBind(Intent intent) { return binder; }
    @Override protected void dump(java.io.FileDescriptor fd, java.io.PrintWriter out, String[] args) {
        try {
            org.json.JSONObject tasks = new org.json.JSONObject(getSharedPreferences(LiquidTasks.STATE, 0).getString("tasks", "{}"));
            int active = 0;
            for (var keys = tasks.keys(); keys.hasNext();) {
                var task = tasks.getJSONObject(keys.next());
                if (task.optBoolean("active") && !task.optBoolean("dismissed")) active++;
            }
            out.println("active_tasks=" + active);
            int posted = 0, promoted = 0;
            for (var n : getSystemService(android.app.NotificationManager.class).getActiveNotifications()) {
                if (n.getTag() == null || !n.getTag().startsWith("liquid:")) continue;
                posted++;
                if (android.os.Build.VERSION.SDK_INT >= 36 && (n.getNotification().flags & android.app.Notification.FLAG_PROMOTED_ONGOING) != 0) promoted++;
            }
            out.println("local_task_notifications=" + posted);
            out.println("promoted_task_notifications=" + promoted);
        } catch (Exception unavailable) { out.println("task_status=UNAVAILABLE"); }
    }
}
