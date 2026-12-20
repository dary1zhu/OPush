package com.coloros.mcs;

import android.app.Service;
import android.content.Intent;
import android.os.Binder;
import android.os.Bundle;
import android.os.IBinder;
import android.os.Parcel;
import android.os.RemoteException;
import android.util.Log;

/** Public MCS endpoint; capture Binder identity before dispatching asynchronous work. */
public final class McsEntryService extends Service {
    private static final String DESCRIPTOR = "com.mcs.aidl.IMcsSdkService";
    private final Binder binder = new Binder() {
        @Override protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) throws RemoteException {
            if (code == INTERFACE_TRANSACTION) { if (reply != null) reply.writeString(DESCRIPTOR); return true; }
            if (code != 1) return super.onTransact(code, data, reply, flags);
            data.enforceInterface(DESCRIPTOR);
            Bundle request;
            try { request = data.readInt() != 0 ? Bundle.CREATOR.createFromParcel(data) : null; }
            catch (RuntimeException malformed) { throw new IllegalArgumentException("Invalid MCS Bundle"); }
            int type = command(request), caller = Binder.getCallingUid();
            ProbeState.record(McsEntryService.this, "binder", type, caller, null);
            SdkCommandDispatcher.enqueue(McsEntryService.this, request, caller);
            if (reply != null) reply.writeNoException();
            return true;
        }
    };
    @Override public IBinder onBind(Intent intent) { ProviderPlatform.start(this); return binder; }
    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        try {
            if (intent == null) return START_NOT_STICKY;
            if ("release".equals(BuildConfig.BUILD_TYPE) && !getSharedPreferences("release_service", 0).getBoolean("enabled", true))
                return START_NOT_STICKY;
            if ("com.heytap.mcs.action.active".equals(intent.getAction())
                    && "acceleratePing".equals(intent.getStringExtra("commandType"))) {
                ProbeState.record(this, "startService", 12321, -1, intent.getAction());
                SdkPing.request(this);
                return START_NOT_STICKY;
            }
            Bundle request = intent.getExtras();
            int type = command(request);
            ProbeState.record(this, "startService", type, -1, intent.getAction());
            if (type == 12291) {
                if (StatisticBatch.accepted(request)) ServiceEventLog.record(this, "SDK_STATISTICS_ACCEPTED");
                return START_NOT_STICKY;
            }
            if (SdkCommandDispatcher.acceptsStartedServiceRegistration(type)) {
                // The official SDK sends 12289 through startService. There is no
                // authenticated initiating UID, so keep cloud credentials and the
                // installed client signer as the registration boundary. Every other
                // state-changing command remains Binder-only.
                ServiceEventLog.recordDiagnostic(this, "SDK_REGISTRATION_STARTED", "",
                        "START_SERVICE", "COMMAND_" + type, "none");
                SdkCommandDispatcher.enqueue(this, request, -1);
                try { ProviderPlatform.start(this); }
                catch (RuntimeException unavailable) { Log.w("McsSdk", "Provider start unavailable"); }
            } else {
                ServiceEventLog.recordDiagnostic(this, "SDK_COMMAND_REJECTED", "",
                        "START_SERVICE", "COMMAND_" + type, "SecurityException");
            }
        } catch (RuntimeException malformed) { Log.w("McsSdk", "Invalid SDK command"); }
        finally { stopSelfResult(startId); }
        return START_NOT_STICKY;
    }
    private static int command(Bundle b) { return CommandPolicy.parse(b == null ? null : b.get("type")); }
    @Override protected void dump(java.io.FileDescriptor fd, java.io.PrintWriter out, String[] args) {
        var state = getSharedPreferences("sdk_command_result", 0);
        out.println("command=" + state.getInt("command", -1));
        out.println("result=" + state.getString("result", "NONE"));
        out.println("failure_class=" + state.getString("failure_class", "none"));
        var enrollment = getSharedPreferences("sdk_enrollment_result", 0);
        out.println("enrollment_result=" + enrollment.getString("result", "NONE"));
        out.println("enrollment_stage=" + enrollment.getString("stage", "NONE"));
        out.println("enrollment_http_status=" + enrollment.getInt("http_status", 0));
        out.println("enrollment_server_code=" + enrollment.getInt("server_code", -1));
    }
}
