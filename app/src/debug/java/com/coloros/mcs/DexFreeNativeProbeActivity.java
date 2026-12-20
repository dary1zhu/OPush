package com.coloros.mcs;

import android.app.Activity;
import android.os.Bundle;
import com.heytap.mcs.cipher.CipherAlgoNative;
import java.util.Arrays;

/** Fixed native file, isolated process, no enrollment, callbacks or cloud traffic. */
public final class DexFreeNativeProbeActivity extends Activity {
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        String result = "JNI_FAILED", failure = "none", stage = "LOAD";
        try {
            NativeCipher.load(this);
            stage = "PROVIDER_INPUTS";
            if (NativeCipher.providerKey().length() != 22 || NativeCipher.providerSecret().length() != 22)
                throw new IllegalStateException();
            stage = "NATIVE_AES_INPUT";
            byte[] key = NativeCipher.nativeAesKey();
            try { if (key.length != 16 && key.length != 24 && key.length != 32) throw new IllegalStateException(); }
            finally { Arrays.fill(key, (byte) 0); }
            result = "JNI_WITHOUT_OEM_DEX_READY";
        } catch (Exception | LinkageError e) { failure = e.getClass().getSimpleName(); }
        getSharedPreferences("dex_free_native_probe", 0).edit().clear().putString("result", result)
                .putString("failure_class", failure).putString("stage", stage).putBoolean("network_sent", false).commit();
        android.widget.TextView view = new android.widget.TextView(this);
        view.setText(result + " / " + failure); setContentView(view);
    }
}
