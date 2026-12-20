package com.coloros.mcs;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Process;
import android.os.SystemClock;
import android.net.Uri;
import android.content.SharedPreferences;
import android.widget.TextView;
import dalvik.system.DexClassLoader;
import java.io.File;
import java.io.FileInputStream;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.Map;

/** Local automatic-input construction only; refuses to run with INTERNET permission. */
public final class RuntimeInputsProbeActivity extends Activity {
    static final String APK_SHA =
            "be04f793683a19b6d30b7fcd2f5372af74d96b1edc1dff951ad13faba9ac0cf2";
    static final String LIB_SHA =
            "2ce49438a6f582ac3606644ef90f5da4d09657b60f75da3682a1061741987cca";

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        TextView text = new TextView(this);
        text.setText("Local automatic input construction. No cloud request.");
        setContentView(text);
        getSharedPreferences("runtime_inputs_probe", MODE_PRIVATE).edit().clear()
                .putString("result", "RUNNING")
                .putLong("started_elapsed_ms", SystemClock.elapsedRealtime()).commit();
        new Thread(() -> runProbe(text), "local-runtime-inputs").start();
    }

    private void runProbe(TextView text) {
        boolean system = (getApplicationInfo().flags & ApplicationInfo.FLAG_SYSTEM) != 0;
        boolean debug = (getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0;
        boolean internet = checkSelfPermission(Manifest.permission.INTERNET) == PackageManager.PERMISSION_GRANTED;
        boolean entered = false, baseContextInitialized = false, appKeyPresent = false, signaturePresent = false;
        boolean supplementaryMapUsed = false, supplementaryIdPresent = false, supplementaryIdPreserved = false;
        int fieldCount = 0, parserCasesPassed = 0;
        Map<String, String> discoveryProfile = java.util.Collections.emptyMap();
        String result = "PRECONDITION_FAILED", stage = "PRECONDITIONS", failure = "none", site = "none";
        try {
            File apk = new File(getFilesDir(), "mcs-crypto-research/MCS.apk");
            File library = new File(getFilesDir(), "mcs-native-research/libheytap_mcs_cipheralgo_fixed.so");
            if (debug && !system && Process.myUid() >= 10000 && !internet) {
                stage = "FIXED_SAMPLE_CHECK";
                requireSample(apk, 64L * 1024 * 1024, APK_SHA);
                requireSample(library, 1024 * 1024, LIB_SHA);
                requireSample(new File(library.getParentFile(), "libmmkv.so"), 1024 * 1024,
                        "a1bdce55eedb05341b0703f99d2050d497d329c03de6e5be21af8feb6254251f");
                // Preserve the original cipher class/loader association for JNI.
                // The existing independent ABI stub must not shadow sample classes.
                DexClassLoader loader = new OriginalCipherLoader(apk.getAbsolutePath(),
                        getCodeCacheDir().getAbsolutePath(), library.getParent(), getClassLoader());
                stage = "SAMPLE_BASE_CONTEXT_INITIALIZATION";
                Class<?> base = loader.loadClass("com.heytap.mcs.BaseApplication");
                // Bind genuine app objects to public holders without starting the full OEM application.
                base.getField("a").set(null, getApplicationContext());
                base.getField("b").set(null, getApplication());
                if (base.getMethod("b").invoke(null) != getApplicationContext()) throw new IllegalStateException();
                baseContextInitialized = true;
                stage = "ORIGINAL_INPUT_INITIALIZER";
                entered = true;
                Class<?> builder = Class.forName("lb.a", true, loader);
                stage = "WORKER_SUPPLEMENTARY_INPUT";
                Class<?> cache = loader.loadClass("fb.c");
                Object deviceId = cache.getMethod("C").invoke(cache.getMethod("v").invoke(null));
                if (!(deviceId instanceof String)) throw new IllegalStateException();
                Map<String, Object> extra = new HashMap<>();
                extra.put("device_id", deviceId);
                supplementaryIdPresent = present(deviceId);
                stage = "ORDINARY_CONTEXT_MAP_CONSTRUCTION";
                supplementaryMapUsed = true;
                Object value = builder.getMethod("b", Context.class, Map.class)
                        .invoke(null, getApplicationContext(), extra);
                if (!(value instanceof Map<?, ?>)) throw new IllegalStateException();
                Map<?, ?> fields = (Map<?, ?>) value;
                fieldCount = fields.size();
                appKeyPresent = present(fields.get("app_key"));
                signaturePresent = present(fields.get("sign"));
                supplementaryIdPreserved = deviceId.equals(fields.get("device_id"));
                if (!supplementaryIdPreserved) throw new IllegalStateException();
                // Never iterate/log/persist values, signatures, identifiers or native returns.
                stage = "HTTPDNS_PUBLIC_PROFILE";
                discoveryProfile = discoveryProfile(loader);
                stage = "SYNTHETIC_RESPONSE_PARSER";
                parserCasesPassed = checkResponseParser(loader);
                stage = "MAP_RETURNED";
                result = appKeyPresent && signaturePresent ? "SIGNED_INPUT_MAP_ASSEMBLED" : "MAP_INPUTS_INCOMPLETE";
            }
        } catch (Exception | LinkageError e) {
            result = "LOCAL_INITIALIZATION_FAILED";
            Throwable cause = e;
            for (int i = 0; i < 6; i++) {
                Throwable next = cause instanceof InvocationTargetException
                        ? ((InvocationTargetException) cause).getTargetException() : cause.getCause();
                if (next == null || next == cause) break;
                cause = next;
            }
            failure = cause.getClass().getSimpleName();
            StackTraceElement[] frames = cause.getStackTrace();
            if (frames.length > 0) site = frames[0].getClassName() + "." + frames[0].getMethodName();
            // Exception text and complete OEM stack traces are deliberately omitted.
        }
        SharedPreferences.Editor report = getSharedPreferences("runtime_inputs_probe", MODE_PRIVATE).edit().clear()
                .putString("result", result).putString("stage", stage)
                .putString("builder_method", "lb.a.b(Context, Map)")
                .putString("failure_class", failure).putString("failure_site", site)
                .putInt("request_field_count", fieldCount)
                .putBoolean("worker_supplementary_map_used", supplementaryMapUsed)
                .putBoolean("supplementary_device_id_nonempty", supplementaryIdPresent)
                .putBoolean("supplementary_device_id_preserved", supplementaryIdPreserved)
                .putInt("synthetic_parser_cases_passed", parserCasesPassed)
                .putBoolean("app_key_present", appKeyPresent).putBoolean("signature_present", signaturePresent)
                .putBoolean("original_initializer_entered", entered)
                .putBoolean("sample_base_context_initialized", baseContextInitialized)
                .putBoolean("report_contains_input_values", false).putBoolean("identity_checks_modified", false)
                .putBoolean("internet_permission_granted", internet)
                .putBoolean("probe_issued_network_request", false)
                .putBoolean("provider_system_app", system).putInt("process_uid", Process.myUid())
                .putString("cloud_registration", "NOT TESTED").putString("push_delivery", "NOT TESTED")
                .putLong("elapsed_ms", SystemClock.elapsedRealtime());
        for (Map.Entry<String, String> field : discoveryProfile.entrySet()) report.putString(field.getKey(), field.getValue());
        report.commit();
        String summary = result + "\n" + stage + "\n" + failure + "\nNo cloud request.";
        runOnUiThread(() -> text.setText(summary));
    }

    private static boolean present(Object value) {
        return value instanceof CharSequence && ((CharSequence) value).length() > 0;
    }

    static Map<String, String> discoveryProfile(ClassLoader loader) throws Exception {
        String value = (String) loader.loadClass("com.heytap.mcs.httpdns.a").getMethod("a").invoke(null);
        return discoveryProfile(value);
    }

    static Map<String, String> discoveryProfile(String value) {
        Uri uri = Uri.parse(value);
        if (!"https".equals(uri.getScheme()) || !java.util.Arrays.asList("httpdns.push.heytapmobi.com",
                "httpdns-push-cn.heytapmobi.com", "httpdns-push.heytapmobile.com",
                "httpdns-euex-push.heytapmobile.com").contains(uri.getHost())
                || !"/getdns/v1".equals(uri.getPath()) || uri.getUserInfo() != null
                || uri.getPort() != -1 || uri.getFragment() != null) throw new IllegalStateException();
        Map<String, String> profile = new HashMap<>();
        profile.put("httpdns_host", uri.getHost());
        for (String field : new String[]{"region_code", "region_mark", "mcs_version", "netType", "brand"}) {
            String entry = uri.getQueryParameter(field);
            if (entry == null || !entry.matches("[A-Za-z0-9 _.-]{0,32}")) throw new IllegalStateException();
            profile.put("httpdns_" + field, entry);
        }
        // Only export whether absent identity inputs can be reproduced without exporting an identifier.
        profile.put("httpdns_device_hash_is_empty_sha256", Boolean.toString(
                "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855".equals(uri.getQueryParameter("deviceId"))));
        profile.put("httpdns_device_query_empty", Boolean.toString("".equals(uri.getQueryParameter("deviceId"))));
        profile.put("httpdns_vaid_empty", Boolean.toString("".equals(uri.getQueryParameter("vaid"))));
        return profile;
    }

    private int checkResponseParser(ClassLoader loader) throws Exception {
        Class<?> worker = loader.loadClass("lb.d");
        Object parser = worker.getConstructor(Context.class, loader.loadClass("ga.a"))
                .newInstance(getApplicationContext(), null);
        Method parse = worker.getMethod("a", String.class);
        String[] inputs = {"", "{", "{}", "{\"code\":0,\"data\":{\"deviceId\":\"synthetic-device\"}}",
                "{\"code\":4001,\"data\":{}}", "{\"code\":0,\"data\":null}",
                "{\"data\":{\"deviceId\":\"synthetic-device\"}}", "{\"code\":0,\"data\":{\"deviceId\":\"\"}}"};
        int passed = 0;
        for (int i = 0; i < inputs.length; i++) {
            Object result = parse.invoke(parser, inputs[i]);
            if (i == 0) {
                if (result != null) throw new IllegalStateException();
            } else {
                int code = (Integer) result.getClass().getMethod("getResultCode").invoke(result);
                if (code != (i == 4 ? 4001 : 0)) throw new IllegalStateException();
                Object model = result.getClass().getMethod("getDeviceIDModel").invoke(result);
                Object id = model == null ? null : model.getClass().getMethod("a").invoke(model);
                if (present(id) != (i == 3 || i == 6)) throw new IllegalStateException();
            }
            passed++;
        }
        return passed;
    }

    static void requireSample(File sample, long limit, String expected) throws Exception {
        if (!expected.equals(sampleSha256(sample, limit))) throw new IllegalStateException();
    }

    static String sampleSha256(File sample, long limit) throws Exception {
        if (!sample.isFile() || sample.length() <= 0 || sample.length() > limit || sample.canWrite())
            throw new IllegalStateException();
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (FileInputStream input = new FileInputStream(sample)) {
            byte[] buffer = new byte[8192];
            for (int n; (n = input.read(buffer)) != -1;) digest.update(buffer, 0, n);
        }
        StringBuilder hex = new StringBuilder();
        for (byte b : digest.digest()) hex.append(String.format(java.util.Locale.ROOT, "%02x", b & 0xff));
        return hex.toString();
    }

    static final class OriginalCipherLoader extends DexClassLoader {
        OriginalCipherLoader(String apk, String cache, String libraryDirectory, ClassLoader parent) {
            super(apk, cache, libraryDirectory, parent);
        }

        @Override protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            if (!name.startsWith("com.heytap.mcs.cipher.")) return super.loadClass(name, resolve);
            synchronized (this) {
                Class<?> type = findLoadedClass(name);
                if (type == null) type = findClass(name);
                if (resolve) resolveClass(type);
                return type;
            }
        }
    }
}
