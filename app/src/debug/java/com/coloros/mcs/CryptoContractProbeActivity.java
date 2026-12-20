package com.coloros.mcs;

import android.app.Activity;
import android.content.pm.ApplicationInfo;
import android.os.Bundle;
import android.os.Process;
import android.os.SystemClock;
import android.util.Base64;
import android.widget.TextView;
import dalvik.system.DexClassLoader;
import java.io.File;
import java.io.FileInputStream;
import java.lang.reflect.Method;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.crypto.Cipher;

/** Fixed local sample, explicit synthetic inputs only. No native or cloud authentication calls. */
public final class CryptoContractProbeActivity extends Activity {
    private static final String SAMPLE_SHA256 =
            "be04f793683a19b6d30b7fcd2f5372af74d96b1edc1dff951ad13faba9ac0cf2";
    private static final String SDK_DEX_SHA256 =
            "0338ee8e7fdf9c26d79748d4ecf77584526e941b5f06ea20b1e21ed6aef3657a";

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        TextView text = new TextView(this);
        text.setText("Local synthetic crypto comparison running. No cloud registration.");
        setContentView(text);
        // A previous successful run must never be mistaken for this asynchronous run.
        getSharedPreferences("crypto_contract_probe", MODE_PRIVATE).edit().clear()
                .putString("result", "RUNNING")
                .putLong("started_elapsed_ms", SystemClock.elapsedRealtime()).commit();
        new Thread(() -> runProbe(text), "local-crypto-contract").start();
    }

    private void runProbe(TextView text) {
        boolean system = (getApplicationInfo().flags & ApplicationInfo.FLAG_SYSTEM) != 0;
        boolean debug = (getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0;
        String result = "PRECONDITION_FAILED", failure = "none", stage = "PRECONDITIONS";
        String failureSite = "none";
        int aesCases = 0, rsaCases = 0, signCases = 0, connectCases = 0, callbackCases = 0;
        try {
            File sample = new File(getFilesDir(), "mcs-crypto-research/MCS.apk");
            if (!debug || system || Process.myUid() < 10000) {
                result = "PRECONDITION_FAILED";
            } else if (!sample.isFile()) result = "MISSING_LOCAL_SAMPLE";
            else if (sample.length() <= 0 || sample.length() > 64L * 1024 * 1024)
                result = "UNEXPECTED_SAMPLE_SIZE";
            else if (sample.canWrite()) result = "SAMPLE_MUST_BE_READ_ONLY";
            else if (!SAMPLE_SHA256.equals(sha256(sample))) result = "SAMPLE_HASH_MISMATCH";
            else {
                stage = "OFFICIAL_SDK_SAMPLE";
                File sdk = new File(getFilesDir(), "mcs-crypto-research/heytap371.zip");
                if (!sdk.isFile() || sdk.length() <= 0 || sdk.length() > 1024 * 1024
                        || sdk.canWrite() || !SDK_DEX_SHA256.equals(sha256(sdk)))
                    throw new IllegalStateException();
                ClassLoader sdkLoader = new DexClassLoader(sdk.getAbsolutePath(),
                        getCodeCacheDir().getAbsolutePath(), null, getClassLoader());
                // No Application startup, default-key overloads or native credential getters.
                DexClassLoader loader = new DexClassLoader(sample.getAbsolutePath(),
                        getCodeCacheDir().getAbsolutePath(), null, getClassLoader());
                stage = "AES_PRIMITIVES";
                Class<?> aes = loader.loadClass("com.heytap.mcs.cipher.AESUtil");
                Method encrypt = aes.getMethod("encrypt", byte[].class, byte[].class, byte[].class);
                Method decrypt = aes.getMethod("decrypt", byte[].class, byte[].class, byte[].class);
                Method encryptZero = aes.getMethod("encrypt", byte[].class, byte[].class);
                Method decryptZero = aes.getMethod("decrypt", byte[].class, byte[].class);
                SecureRandom random = new SecureRandom();
                for (int keyBytes : new int[]{16, 24, 32}) {
                    byte[] key = new byte[keyBytes];
                    random.nextBytes(key);
                    for (int bytes : new int[]{0, 1, 15, 16, 17, 31, 32, 255, 256}) {
                        byte[] plain = new byte[bytes];
                        random.nextBytes(plain);
                        for (boolean zeroIv : new boolean[]{false, true}) {
                            byte[] iv = new byte[16];
                            if (!zeroIv) random.nextBytes(iv);
                            byte[] own = SessionCrypto.encrypt(key, iv, plain);
                            byte[] vendor = (byte[]) (zeroIv
                                    ? encryptZero.invoke(null, key, plain)
                                    : encrypt.invoke(null, key, iv, plain));
                            require(Arrays.equals(own, vendor));
                            require(Arrays.equals(plain, SessionCrypto.decrypt(key, iv, vendor)));
                            byte[] decoded = (byte[]) (zeroIv
                                    ? decryptZero.invoke(null, key, own)
                                    : decrypt.invoke(null, key, iv, own));
                            require(Arrays.equals(plain, decoded));
                            aesCases++;
                        }
                        Arrays.fill(plain, (byte) 0);
                    }
                    Arrays.fill(key, (byte) 0);
                }
                // These RSA keys are generated for this experiment, not read from the OEM sample.
                stage = "RSA_PRIMITIVES";
                Method rsa = loader.loadClass("com.heytap.mcs.cipher.RSAUtil")
                        .getMethod("encrypt", String.class, byte[].class);
                for (int bits : new int[]{1024, 2048}) {
                    KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
                    generator.initialize(bits);
                    KeyPair pair = generator.generateKeyPair();
                    String publicKey = Base64.encodeToString(pair.getPublic().getEncoded(), Base64.NO_WRAP);
                    for (int size : new int[]{0, 16, 32, bits / 8 - 11}) {
                        byte[] plain = new byte[size];
                        random.nextBytes(plain);
                        byte[] vendor = (byte[]) rsa.invoke(null, publicKey, plain);
                        byte[] own = SessionCrypto.wrap(pair.getPublic(), plain);
                        Cipher decoder = Cipher.getInstance("RSA/ECB/PKCS1Padding");
                        decoder.init(Cipher.DECRYPT_MODE, pair.getPrivate());
                        require(Arrays.equals(plain, decoder.doFinal(vendor)));
                        require(Arrays.equals(plain, decoder.doFinal(own)));
                        rsaCases++;
                        Arrays.fill(plain, (byte) 0);
                    }
                }
                byte[] generated = SessionCrypto.newAesKey();
                require(generated.length == 16);
                byte[] iv = new byte[16];
                byte[] plain = new byte[]{1, 2, 3};
                require(Arrays.equals(SessionCrypto.encrypt(generated, iv, plain),
                        (byte[]) encrypt.invoke(null, generated, iv, plain)));
                Arrays.fill(generated, (byte) 0);
                Method signer = loader.loadClass("com.heytap.mcs.cipher.SignUtil")
                        .getMethod("getSignature", Map.class, String.class);
                stage = "SIGNATURES";
                String syntheticSecret = "local-probe-only-测试";
                for (Map<String, String> fields : signingFixtures()) {
                    Map<String, String> before = new LinkedHashMap<>(fields);
                    String expected = (String) signer.invoke(null, fields, syntheticSecret);
                    require(EnrollmentSigner.sign(fields, syntheticSecret).equals(expected));
                    require(before.equals(fields));
                    signCases++;
                }
                stage = "CONNECT_FRAMES";
                connectCases = McsConnectContract.verify(loader);
                stage = "SDK_CALLBACK_ENVELOPES";
                callbackCases = SdkCallbackContract.verify(sdkLoader);
                stage = "COMPLETE";
                result = "SYNTHETIC_CRYPTO_MATCH";
            }
        } catch (Exception | LinkageError e) {
            result = "COMPARISON_FAILED";
            Throwable cause = e;
            for (int i = 0; i < 6 && cause.getCause() != null; i++) cause = cause.getCause();
            failure = cause.getClass().getSimpleName();
            StackTraceElement[] frames = cause.getStackTrace();
            if (frames.length > 0) failureSite = frames[0].getClassName() + "." + frames[0].getMethodName();
        }
        getSharedPreferences("crypto_contract_probe", MODE_PRIVATE).edit().clear()
                .putString("result", result).putString("failure_class", failure)
                .putString("stage", stage)
                .putString("failure_site", failureSite)
                .putInt("aes_cases", aesCases).putInt("rsa_cases", rsaCases)
                .putInt("signature_cases", signCases)
                .putInt("connect_frame_cases", connectCases)
                .putInt("callback_envelope_cases", callbackCases)
                .putString("official_sdk_dex_sha256", SDK_DEX_SHA256)
                .putInt("process_uid", Process.myUid()).putBoolean("provider_system_app", system)
                .putBoolean("synthetic_keys_only", true).putBoolean("native_methods_invoked", false)
                .putBoolean("identity_checks_modified", false).putBoolean("network_attempted", false)
                .putString("cloud_registration", "NOT TESTED")
                .putString("push_delivery", "NOT TESTED")
                .putLong("elapsed_ms", SystemClock.elapsedRealtime()).commit();
        String summary = result + "\nAES cases: " + aesCases + "\nRSA cases: " + rsaCases
                + "\nSignature cases: " + signCases
                + "\nCONNECT frames: " + connectCases
                + "\nCallback envelopes: " + callbackCases
                + "\n" + failure + "\nNo cloud registration or push test.";
        runOnUiThread(() -> text.setText(summary));
    }

    private static void require(boolean ok) {
        if (!ok) throw new IllegalStateException();
    }

    private static List<Map<String, String>> signingFixtures() {
        List<Map<String, String>> fixtures = new ArrayList<>();
        fixtures.add(new LinkedHashMap<>());
        Map<String, String> normal = new LinkedHashMap<>();
        normal.put("b", "two"); normal.put("a", "one"); fixtures.add(normal);
        Map<String, String> reordered = new LinkedHashMap<>();
        reordered.put("a", "one"); reordered.put("b", "two"); fixtures.add(reordered);
        Map<String, String> omitted = new LinkedHashMap<>();
        omitted.put("a", ""); omitted.put("b", null); omitted.put("", "ignored");
        omitted.put("x", "kept"); fixtures.add(omitted);
        Map<String, String> unicode = new LinkedHashMap<>();
        unicode.put("city", "测试"); unicode.put("字段", "值"); fixtures.add(unicode);
        Map<String, String> delimiters = new LinkedHashMap<>();
        delimiters.put("a&b", "c=d"); delimiters.put("space", " "); fixtures.add(delimiters);
        Map<String, String> oldSignature = new LinkedHashMap<>();
        oldSignature.put("sign", "synthetic"); oldSignature.put("app_key", "synthetic");
        fixtures.add(oldSignature);
        Map<String, String> many = new LinkedHashMap<>();
        for (int i = 31; i >= 0; i--) many.put("field_" + i, "value_" + i);
        fixtures.add(many);
        return fixtures;
    }

    private static String sha256(File sample) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (FileInputStream input = new FileInputStream(sample)) {
            byte[] buffer = new byte[8192];
            for (int n; (n = input.read(buffer)) != -1;) digest.update(buffer, 0, n);
        }
        StringBuilder hex = new StringBuilder();
        for (byte b : digest.digest()) hex.append(String.format(java.util.Locale.ROOT, "%02x", b & 0xff));
        return hex.toString();
    }
}
