package com.coloros.mcs;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;

final class SdkRegistrationCallback {
    // Sync persistence is intentional: state must survive a process exit before proceeding.
    @android.annotation.SuppressLint("ApplySharedPref")
    static void deliverFromService(Context context, Bundle input) {
        new Thread(() -> {
            Intent encoded = null;
            String result = "CALLBACK_DISPATCH_FAILED", failure = "none", stage = "VERIFY_CLIENT";
            String target = "";
            try {
                target = input.getString("appPackage", "");
                String mini = new SdkRequest(input).mini;
                context.getPackageManager().getPackageInfo(target, 0);
                if (!ClientRegistrationStore.accepted(context, target, mini)) throw new IllegalStateException();
                String registration = ClientRegistrationStore.registrationId(context, target, mini);
                ProviderPlatform.onRegistered(context, target);
                stage = "ENCODE_CALLBACK";
                encoded = RegistrationCallbackFrame.encode(context, input, registration,
                        SdkCallbackCrypto::encrypt, SdkCallbackCrypto.usesAes(context, target));
                stage = "START_CALLBACK";
                var component = RegistrationCallbackDelivery.start(context, encoded);
                if (component == null || !target.equals(component.getPackageName())) throw new IllegalStateException();
                result = "CALLBACK_DISPATCHED";
            } catch (Exception | LinkageError error) { failure = ServiceEventLog.exceptionType(error); }
            finally {
                if (encoded != null) encoded.replaceExtras((Bundle) null);
                input.clear();
                ServiceEventLog.recordDiagnostic(context, result, target, stage, result, failure);
                context.getSharedPreferences("registration_callback_delivery", 0).edit().clear()
                        .putString("result", result).putString("stage", stage).putString("failure_class", failure)
                        .putBoolean("component_start_accepted", "CALLBACK_DISPATCHED".equals(result))
                        .putBoolean("sdk_acceptance_verified", false).putBoolean("cloud_registration_repeated", false)
                        .putBoolean("test_message_sent", false).putBoolean("started_sender_authenticated", false).commit();
            }
        }, "callback-service-delivery").start();
    }
}
