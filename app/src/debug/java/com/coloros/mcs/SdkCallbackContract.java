package com.coloros.mcs;

import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;

/** Cross-check generated inputs with official SDK public APIs, never default keys. */
final class SdkCallbackContract {
    static int verify(ClassLoader sdk) throws Exception {
        Class<?> aes = sdk.loadClass("com.heytap.msp.push.encrypt.AESEncrypt");
        Method sdkEncrypt = aes.getMethod("encrypt", String.class, String.class);
        Method sdkDecrypt = aes.getMethod("decrypt", String.class, String.class);
        int cases = 0;
        for (int length : new int[]{16, 24, 32}) {
            byte[] key = new byte[length];
            new SecureRandom().nextBytes(key);
            String encodedKey = Base64.getEncoder().encodeToString(key);
            for (String plain : new String[]{"", "a", "测试😀", repeated(15), repeated(16),
                    repeated(17), repeated(255), repeated(256)}) {
                byte[] bytes = plain.getBytes(StandardCharsets.UTF_8);
                String client = (String) sdkEncrypt.invoke(null, encodedKey, plain);
                String own = SdkCallbackFrame.encrypt(key, bytes);
                if (!Arrays.equals(bytes, SdkCallbackFrame.decrypt(key, client))
                        || !plain.equals(sdkDecrypt.invoke(null, encodedKey, own)))
                    throw new IllegalStateException();
                cases++;
            }
            Arrays.fill(key, (byte) 0);
        }
        return cases;
    }

    private static String repeated(int count) {
        char[] characters = new char[count];
        Arrays.fill(characters, 'x');
        return new String(characters);
    }
}
