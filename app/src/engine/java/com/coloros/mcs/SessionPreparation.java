package com.coloros.mcs;

import android.content.Context;
import java.util.Arrays;

final class SessionPreparation {
    // Sync persistence is intentional: state must survive a process exit before proceeding.
    @android.annotation.SuppressLint("ApplySharedPref")
    static PreparedSession prepare(Context context) {
        String stage = "PRECONDITIONS", failure = "none";
        byte[] key = null, metadata = null, frame = null;
        String[] fields = null;
        try {
            if ("release".equals(BuildConfig.BUILD_TYPE)) ReleaseRuntime.prepare(context);
            ProtocolSelfCheck.verify();
            context.getSharedPreferences("owned_protocol_preflight", 0).edit()
                    .putInt("version", ProtocolSelfCheck.VERSION).putString("result", "OWNED_PROTOCOL_READY").commit();
            if (!DeviceEnrollment.accepted(context)) throw new IllegalStateException("DEVICE_STATE");
            stage = "NATIVE";
            NativeCipher.load(context);
            stage = "PUBLIC_KEY";
            var wrappingKey = VendorRuntime.sessionPublicKey(context);
            stage = "INPUTS";
            metadata = PushInputs.metadata(context);
            key = McsSessionMaterial.newProtocolKey();
            String deviceId = PushInputs.deviceId(context);
            String providerKey = NativeCipher.providerKey();
            String providerSecret = NativeCipher.providerSecret();
            ServiceEventLog.recordAuthInputSummary(context, deviceId, providerKey, providerSecret, metadata);
            fields = McsSessionMaterial.fields(key, wrappingKey, deviceId, providerKey, providerSecret, metadata);
            int cursor = context.getSharedPreferences(CnNotificationReceipt.STATE, 0).getInt("cursor", -1);
            if (cursor < -1) throw new IllegalStateException("CURSOR");
            frame = McsConnectFrame.encode(600, fields, cursor);
            context.getSharedPreferences("session_independent_inputs_preflight", 0).edit()
                    .putString("result", "SESSION_INPUTS_READY").putBoolean("original_dex_loaded", false).commit();
            return new PreparedSession("SESSION_INPUTS_READY", frame, key);
        } catch (Exception | LinkageError error) {
            failure = error.getClass().getSimpleName();
            if (key != null) Arrays.fill(key, (byte) 0);
            if (frame != null) Arrays.fill(frame, (byte) 0);
        } finally {
            if (metadata != null) Arrays.fill(metadata, (byte) 0);
            if (fields != null) Arrays.fill(fields, null);
        }
        context.getSharedPreferences("session_independent_inputs_preflight", 0).edit()
                .putString("result", "SESSION_INPUTS_FAILED").putString("stage", stage)
                .putString("failure_class", failure).putBoolean("original_dex_loaded", false).commit();
        ServiceEventLog.recordDiagnostic(context, "SESSION_INPUTS_FAILED", "", stage, "INPUTS_FAILED", failure);
        return new PreparedSession("SESSION_INPUTS_FAILED", null, null);
    }
}
