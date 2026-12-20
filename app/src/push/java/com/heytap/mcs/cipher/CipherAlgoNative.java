package com.heytap.mcs.cipher;

import android.content.Context;

/**
 * Independently declared JNI ABI for the retained native implementation.
 * No OEM Java implementation is included. Values are consumed transiently by the provider.
 * The native binary remains a private OEM dependency.
 */
public final class CipherAlgoNative {
    private CipherAlgoNative() {}

    // NativeCipher validates a pinned SHA-256 and size before delegating to this loader.
    @android.annotation.SuppressLint("UnsafeDynamicallyLoadedCode")
    public static void loadOnly(String absolutePath) {
        System.load(absolutePath);
    }

    public static native byte[] nativeGenerateAESKey(Context context);
    public static native byte[] nativeGetApiKey();
    public static native byte[] nativeGetApiSecret();
    public static native byte[] nativeAESEncrypt(byte[] value, int a, int b);
    public static native byte[] nativeAESDecrypt(byte[] value, int a, int b);
    public static native byte[] nativeGetOrigApiKey();
    public static native byte[] nativeGetOrigApiSecret();
    public static native byte[] nativeGetAesKey();
    public static native byte[] nativeRSADecrypt(String value);
    public static native byte[] nativeRSADecryptV2(String value);
}
