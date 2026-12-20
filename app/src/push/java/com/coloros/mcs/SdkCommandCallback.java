package com.coloros.mcs;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;

final class SdkCommandCallback {
    // Sync persistence is intentional: state must survive a process exit before proceeding.
    @android.annotation.SuppressLint("ApplySharedPref")
    static void deliver(Context context, Bundle request, int command, int code, String content) {
        Intent encoded = null;
        String result = "CALLBACK_DISPATCH_FAILED", stage = "ENCODE_CALLBACK", failure = "none";
        String app = "";
        try {
            app = request.getString("appPackage");
            encoded = RegistrationCallbackFrame.encodeCommand(context, request, command, code, content,
                    SdkCallbackCrypto::encrypt, SdkCallbackCrypto.usesAes(context, app));
            stage = "START_CALLBACK";
            var target = RegistrationCallbackDelivery.start(context, encoded);
            if (target != null && app.equals(target.getPackageName())) result = "CALLBACK_DISPATCHED";
            else failure = "IllegalStateException";
        } catch (Exception | LinkageError error) { failure = ServiceEventLog.exceptionType(error); }
        finally {
            if (encoded != null) encoded.replaceExtras((Bundle) null);
            ServiceEventLog.recordDiagnostic(context, result, app, stage, result, failure);
            context.getSharedPreferences("registration_callback_delivery", 0).edit()
                    .putString("result", result).putInt("command", command)
                    .putString("stage", stage).putString("failure_class", failure)
                    .putBoolean("component_start_accepted", result.equals("CALLBACK_DISPATCHED"))
                    .putBoolean("sdk_acceptance_verified", false).commit();
        }
    }
}
