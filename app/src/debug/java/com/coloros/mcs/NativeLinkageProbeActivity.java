package com.coloros.mcs;

import android.app.Activity;
import android.content.pm.ApplicationInfo;
import android.os.Bundle;
import android.os.Process;
import android.os.SystemClock;
import android.widget.TextView;
import com.heytap.mcs.cipher.CipherAlgoNative;
import java.io.File;
import java.io.FileInputStream;
import java.security.MessageDigest;

/** Debug-only, fixed-sample linkage experiment. No Intent-controlled library path. */
public final class NativeLinkageProbeActivity extends Activity {
    private static final String SAMPLE_SHA256 =
            "2ce49438a6f582ac3606644ef90f5da4d09657b60f75da3682a1061741987cca";

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        boolean system = (getApplicationInfo().flags & ApplicationInfo.FLAG_SYSTEM) != 0;
        boolean debug = (getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0;
        String result = "PRECONDITION_FAILED";
        String failureClass = "none";
        if (debug && !system && Process.myUid() >= 10000) {
            File sample = new File(getFilesDir(),
                    "mcs-native-research/libheytap_mcs_cipheralgo_fixed.so");
            if (!sample.isFile()) result = "MISSING_LOCAL_SAMPLE";
            else if (sample.length() <= 0 || sample.length() > 1024 * 1024)
                result = "UNEXPECTED_SAMPLE_SIZE";
            else if (sample.canWrite()) result = "SAMPLE_MUST_BE_READ_ONLY";
            else {
                try {
                    if (!SAMPLE_SHA256.equals(sha256(sample))) result = "SAMPLE_HASH_MISMATCH";
                    else {
                        // No native crypto, credential, identifier or networking method is called.
                        CipherAlgoNative.loadOnly(sample.getAbsolutePath());
                        result = "JNI_LINKAGE_REGISTERED";
                    }
                } catch (Exception | LinkageError e) {
                    result = "JNI_LINKAGE_FAILED";
                    failureClass = e.getClass().getSimpleName();
                    // Do not persist an exception message or vendor data.
                }
            }
        }
        getSharedPreferences("native_linkage_probe", MODE_PRIVATE).edit().clear()
                .putString("result", result).putString("failure_class", failureClass)
                .putBoolean("provider_system_app", system)
                .putInt("process_uid", Process.myUid())
                .putBoolean("process_64_bit", Process.is64Bit())
                .putBoolean("native_credential_methods_invoked", false)
                .putString("cloud_registration", "NOT IMPLEMENTED")
                .putString("push_delivery", "NOT IMPLEMENTED")
                .putLong("elapsed_ms", SystemClock.elapsedRealtime()).commit();
        TextView text = new TextView(this);
        text.setText("Local native linkage research\n" + result + "\n" + failureClass
                + "\nNo cloud registration or push test.");
        setContentView(text);
    }

    private static String sha256(File sample) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (FileInputStream input = new FileInputStream(sample)) {
            byte[] buffer = new byte[8192];
            for (int n; (n = input.read(buffer)) != -1;) digest.update(buffer, 0, n);
        }
        StringBuilder output = new StringBuilder();
        for (byte b : digest.digest()) output.append(String.format(java.util.Locale.ROOT,
                "%02x", b & 0xff));
        return output.toString();
    }
}
