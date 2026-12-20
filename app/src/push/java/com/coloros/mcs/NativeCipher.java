package com.coloros.mcs;

import android.content.Context;
import com.heytap.mcs.cipher.CipherAlgoNative;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.Arrays;

/** The sole boundary to the retained, pinned native provider implementation. */
final class NativeCipher {
    static final String SHA = "2ce49438a6f582ac3606644ef90f5da4d09657b60f75da3682a1061741987cca";
    private static boolean loaded;

    static synchronized void load(Context context) throws Exception {
        if (loaded) return;
        File source = new File(context.getFilesDir(), "mcs-native-research/libheytap_mcs_cipheralgo_fixed.so");
        if (!source.isFile() || source.length() <= 0 || source.length() > 1048576 || source.canWrite())
            throw new IllegalStateException("NATIVE_FILE");
        byte[] bytes = Files.readAllBytes(source.toPath());
        if (!SHA.equals(McsSessionMaterial.hex(MessageDigest.getInstance("SHA-256").digest(bytes), false)))
            throw new IllegalStateException("NATIVE_HASH");
        CipherAlgoNative.loadOnly(source.getAbsolutePath());
        loaded = true;
    }

    static String providerKey() { return text(CipherAlgoNative.nativeGetOrigApiKey()); }
    static String providerSecret() { return text(CipherAlgoNative.nativeGetOrigApiSecret()); }
    static byte[] nativeAesKey() {
        byte[] encoded = CipherAlgoNative.nativeGetAesKey();
        try { return encoded.clone(); }
        finally { if (encoded != null) Arrays.fill(encoded, (byte) 0); }
    }

    private static String text(byte[] value) {
        if (value == null || value.length != 22) throw new IllegalStateException("NATIVE_INPUT");
        try { return new String(value, StandardCharsets.UTF_8); }
        finally { Arrays.fill(value, (byte) 0); }
    }
}
