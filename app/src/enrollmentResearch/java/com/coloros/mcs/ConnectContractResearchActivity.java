package com.coloros.mcs;

import android.app.Activity;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.os.Bundle;
import android.os.Process;
import android.widget.TextView;
import dalvik.system.DexClassLoader;
import java.io.File;

/** Synthetic CONNECT/control comparison; no enrollment initialization or private cloud state. */
public final class ConnectContractResearchActivity extends Activity {
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        TextView view = new TextView(this);
        view.setText("Comparing synthetic CONNECT frames offline. No cloud session.");
        setContentView(view);
        new Thread(() -> {
            String result = inspect(this);
            runOnUiThread(() -> view.setText(result + "\nSynthetic inputs only. No cloud session."));
        }, "connect-contract-preflight").start();
    }

    static String inspect(Context context) {
        var report = context.getSharedPreferences("connect_contract_preflight", MODE_PRIVATE);
        report.edit().clear().putString("result", "RUNNING").commit();
        String result = "CONNECT_CONTRACT_FAILED", stage = "PRECONDITIONS", failure = "none";
        String failureSite = "none";
        String contractFailure = "none";
        String version = "none", sha = "none";
        String schema = "{}";
        int cases = 0, responseCases = 0, cryptoCases = 0, downlinkCases = 0, envelopeCases = 0;
        try {
            int flags = context.getApplicationInfo().flags;
            if (((flags & ApplicationInfo.FLAG_DEBUGGABLE) == 0 && !"release".equals(BuildConfig.BUILD_TYPE))
                    || (flags & ApplicationInfo.FLAG_SYSTEM) != 0 || Process.myUid() < 10000)
                throw new IllegalStateException();
            stage = "FIXED_SAMPLE";
            ReleaseRuntime.validate(context);
            version = ReleaseRuntime.VERSION;
            sha = ReleaseRuntime.HASHES[0];
            stage = "SYNTHETIC_CONNECT_COMPARISON";
            ClassLoader loader = new DexClassLoader(ReleaseRuntime.dexPath(context),
                    context.getCodeCacheDir().getAbsolutePath(), null, context.getClassLoader());
            cases = McsConnectContract.verify(loader);
            if (cases != 142) throw new IllegalStateException();
            stage = "SYNTHETIC_CONTROL_COMPARISON";
            responseCases = McsSessionContract.verify(loader);
            if (responseCases != 3074) throw new IllegalStateException();
            stage = "SYNTHETIC_SESSION_CRYPTO_COMPARISON";
            cryptoCases = McsSessionContract.verifyMaterial(loader);
            if (cryptoCases != 9) throw new IllegalStateException();
            stage = "SYNTHETIC_DOWNLINK_COMPARISON";
            downlinkCases = McsDownlinkContract.verify(loader);
            if (downlinkCases != 441) throw new IllegalStateException();
            stage = "SYNTHETIC_PUSH_ENVELOPE_COMPARISON";
            envelopeCases = McsEnvelopeContract.verify(loader);
            if (envelopeCases != 45) throw new IllegalStateException();
            stage = "DOWNLINK_SCHEMA_METADATA";
            schema = McsDownlinkContract.schema(loader);
            result = "CONNECT_CONTRACT_MATCH";
        } catch (Exception | LinkageError e) {
            Throwable cause = e;
            for (int i = 0; i < 6 && cause.getCause() != null; i++) cause = cause.getCause();
            failure = cause.getClass().getSimpleName();
            if (cause.getMessage() != null && cause.getMessage().matches(
                    "(PUBLISH_HEADER|ACK_ID_BOUNDARY|PUBLISH_FIELDS|PUSH_ENVELOPE)_MISMATCH(_-?[0-9]+)*"))
                contractFailure = cause.getMessage();
            if (cause.getStackTrace().length > 0)
                failureSite = cause.getStackTrace()[0].getClassName() + "." + cause.getStackTrace()[0].getMethodName();
        }
        report.edit().clear().putString("result", result).putString("stage", stage)
                .putString("failure_class", failure).putString("sample_version", version)
                .putString("failure_site", failureSite)
                .putString("synthetic_contract_failure", contractFailure)
                .putString("sample_sha256", sha).putInt("connect_frame_cases", cases)
                .putInt("control_frame_cases", responseCases)
                .putInt("session_crypto_cases", cryptoCases)
                .putInt("downlink_codec_cases", downlinkCases)
                .putInt("push_envelope_cases", envelopeCases)
                .putString("downlink_schema", schema)
                .putBoolean("synthetic_inputs_only", true).putBoolean("network_request_sent", false)
                .putBoolean("cloud_state_read", false).putBoolean("sdk_callback_sent", false)
                .putBoolean("cloud_session_verified", false).commit();
        return result;
    }
}
