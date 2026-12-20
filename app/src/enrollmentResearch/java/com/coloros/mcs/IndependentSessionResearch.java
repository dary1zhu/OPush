package com.coloros.mcs;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.os.Process;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.KeyFactory;
import java.security.spec.X509EncodedKeySpec;
import java.util.Arrays;

/** Research-only automatic input use in memory; never persists or exports provider credentials. */
final class IndependentSessionResearch {
    static final String REPORT = "session_independent_inputs_preflight";
    private static final String PUBLIC_KEY_SHA =
            "0a4433ab2ffcb20690aa6e65e7711e763480cfbd9d86b726d6bdf513a553c7f0";

    static SessionInputsResearchActivity.Prepared prepare(Context context) {
        var report = context.getSharedPreferences(REPORT, Context.MODE_PRIVATE);
        report.edit().clear().putString("result", "RUNNING").commit();
        String result = "SESSION_INPUTS_FAILED", stage = "PRECONDITIONS", failure = "none", site = "none";
        boolean own = false, cn = false, inputs = false, matches = false;
        byte[] key = null, metadata = null, frame = null;
        String[] fields = null;
        ClassLoader runtime = null;
        try {
            var contract = context.getSharedPreferences("connect_contract_preflight", Context.MODE_PRIVATE);
            int flags = context.getApplicationInfo().flags;
            if (((flags & ApplicationInfo.FLAG_DEBUGGABLE) == 0 && !"release".equals(BuildConfig.BUILD_TYPE))
                    || (flags & ApplicationInfo.FLAG_SYSTEM) != 0
                    || Process.myUid() < 10000 || !"CONNECT_CONTRACT_MATCH".equals(contract.getString("result", ""))
                    || contract.getInt("session_crypto_cases", 0) != 9)
                throw new IllegalStateException();
            stage = "OWN_DEVICE_STATE";
            String deviceId = context.getSharedPreferences("enrollment_state", Context.MODE_PRIVATE)
                    .getString("device_id", "");
            if (deviceId.isEmpty() || deviceId.length() > 4096
                    || !DeviceEnrollmentResearchActivity.deviceEnrollmentAccepted(context))
                throw new IllegalStateException();
            stage = "FIXED_RUNTIME";
            runtime = AppRegistrationResearchActivity.loadRuntime(context);
            Object identity = runtime.loadClass("of.c").getMethod("d").invoke(null);
            identity.getClass().getMethod("l", String.class).invoke(identity, deviceId);
            Object cache = runtime.loadClass("cc.c").getMethod("v").invoke(null);
            own = deviceId.equals(cache.getClass().getMethod("s").invoke(cache));
            cn = "CN".equals(RuntimeInputsProbeActivity.discoveryProfile(runtime).get("httpdns_region_code"));
            if (!own || !cn) throw new IllegalStateException();
            stage = "PINNED_PUBLIC_KEY";
            File source = new File(context.getFilesDir(), "mcs-crypto-research/session-public.der");
            RuntimeInputsProbeActivity.requireSample(source, 1024, PUBLIC_KEY_SHA);
            var publicKey = KeyFactory.getInstance("RSA").generatePublic(
                    new X509EncodedKeySpec(Files.readAllBytes(source.toPath())));
            stage = "OWN_METADATA";
            metadata = metadata(context, runtime);
            stage = "AUTOMATIC_PROVIDER_INPUTS";
            // Same original input getters used internally by accepted device enrollment.
            // Values stay in this process; only their independently encrypted fields leave it.
            Class<?> cipher = runtime.loadClass("com.heytap.mcs.cipher.McsCipher");
            String providerKey = (String) cipher.getMethod("getOrigApiKey").invoke(null);
            String providerSecret = (String) cipher.getMethod("getOrigApiSecret").invoke(null);
            if (providerKey == null || providerSecret == null
                    || providerKey.getBytes(StandardCharsets.UTF_8).length != 22
                    || providerSecret.getBytes(StandardCharsets.UTF_8).length != 22)
                throw new IllegalStateException();
            inputs = true;
            stage = "INDEPENDENT_SESSION_MATERIAL";
            key = McsSessionMaterial.newProtocolKey();
            fields = McsSessionMaterial.fields(key, publicKey, deviceId, providerKey, providerSecret, metadata);
            providerKey = null; providerSecret = null;
            if (!SessionInputsResearchActivity.validEnvelope(fields[5])) throw new IllegalStateException();
            stage = "EXPLICIT_CONNECT_FRAME_MATCH";
            int cursor = context.getSharedPreferences(CnNotificationReceipt.STATE, Context.MODE_PRIVATE)
                    .getInt("cursor", (Integer) cache.getClass().getMethod("z").invoke(cache));
            frame = McsConnectFrame.encode(600, fields, cursor);
            McsConnectContract.verifyFields(runtime, fields, 600, cursor);
            matches = true;
            result = "SESSION_INPUTS_READY";
        } catch (Exception | LinkageError e) {
            Throwable cause = e;
            for (int i = 0; i < 6 && cause.getCause() != null; i++) cause = cause.getCause();
            failure = cause.getClass().getSimpleName();
            if (cause.getStackTrace().length > 0)
                site = cause.getStackTrace()[0].getClassName() + "." + cause.getStackTrace()[0].getMethodName();
        } finally {
            if (metadata != null) Arrays.fill(metadata, (byte) 0);
            if (fields != null) Arrays.fill(fields, null);
            if (!matches) {
                if (key != null) Arrays.fill(key, (byte) 0);
                if (frame != null) Arrays.fill(frame, (byte) 0);
            }
        }
        if (!matches) android.util.Log.w("McsCnSession", "Session preparation failed: " + stage + "/" + failure);
        report.edit().clear().putString("result", result).putString("stage", stage)
                .putString("failure_class", failure).putString("failure_site", site)
                .putBoolean("own_device_id_restored", own).putBoolean("cn_region", cn)
                .putBoolean("runtime_provider_inputs_valid_shape", inputs)
                .putBoolean("connect_frame_matches", matches).putBoolean("network_request_sent", false)
                .putBoolean("provider_inputs_exported_or_persisted", false)
                .putBoolean("native_identity_check_modified", false).putBoolean("sdk_callback_sent", false).commit();
        return new SessionInputsResearchActivity.Prepared(result, matches ? frame : null, runtime,
                matches ? key : null);
    }

    private static byte[] metadata(Context context, ClassLoader runtime) throws Exception {
        context = context.getApplicationContext();
        Object builder = runtime.loadClass("com.heytap.push.proto.PushProto$ConnectionMetaData")
                .getMethod("newBuilder").invoke(null);
        String[][] strings = {
                {"setNetworkType", "ua.b", "j", "context"}, {"setRegionCode",
                "com.heytap.mcs.biz.location.region.McsRegionUtil", "d", ""},
                {"setTimezoneCode", "ii.s", "d", ""}, {"setMcsVersion", "pa.c", "s", "context"},
                {"setModel", "xa.a", "j", ""}, {"setDuid", "of.e", "c", "context"},
                {"setOuid", "of.e", "g", "context"}, {"setOsVersion", "xa.a", "k", ""},
                {"setImei", "fc.a", "i", "context"}, {"setBrand", "xa.a", "g", ""}};
        for (String[] field : strings) {
            Class<?> helper = runtime.loadClass(field[1]);
            Object value = field[3].isEmpty() ? helper.getMethod(field[2]).invoke(null)
                    : helper.getMethod(field[2], Context.class).invoke(null, context);
            builder.getClass().getMethod(field[0], String.class).invoke(builder, value);
        }
        Class<?> location = runtime.loadClass("kc.a");
        Object coordinates = location.getMethod("a").invoke(location.getMethod("b").invoke(null));
        String[][] coordinatesFields = {{"setLocationX", "c"}, {"setLocationY", "d"},
                {"setProvince", "e"}, {"setCity", "a"}, {"setDistrict", "b"}};
        for (String[] field : coordinatesFields)
            builder.getClass().getMethod(field[0], String.class).invoke(builder,
                    coordinates.getClass().getMethod(field[1]).invoke(coordinates));
        boolean omit = (Boolean) runtime.loadClass("xa.a").getMethod("s", Context.class).invoke(null, context)
                || (Boolean) runtime.loadClass("com.heytap.mcs.biz.statistics.McsStatConfig")
                .getMethod("banWifiSsid").invoke(null);
        Object wifi = runtime.loadClass("ua.b").getMethod("d", Context.class, boolean.class)
                .invoke(null, context, !omit);
        builder.getClass().getMethod("setWifiSsid", String.class).invoke(builder, wifi);
        var singleton = runtime.loadClass("com.heytap.mcs.opush.mmkv.b$a").getDeclaredField("a");
        singleton.setAccessible(true);
        Object resetStore = singleton.get(null);
        Object reset = resetStore.getClass().getMethod("h", String.class, boolean.class)
                .invoke(resetStore, "is_reset", true);
        Object timeStore = runtime.loadClass("com.heytap.mcs.opush.mmkv.j").getMethod("n").invoke(null);
        long resetTime = (Long) timeStore.getClass().getMethod("l", String.class, long.class)
                .invoke(timeStore, "reset_time", 0L);
        builder.getClass().getMethod("setIsReset", boolean.class).invoke(builder, reset);
        builder.getClass().getMethod("setResetTime", String.class).invoke(builder, Long.toString(resetTime / 1000));
        Object user = runtime.loadClass("com.heytap.mcs.utils.c").getMethod("b", Context.class).invoke(null, context);
        builder.getClass().getMethod("setUserId", int.class).invoke(builder, user);
        Class<?> sleep = runtime.loadClass("cb.a");
        Object sleepValue = sleep.getMethod("e").invoke(sleep.getMethod("c").invoke(null));
        builder.getClass().getMethod("setSleep", int.class).invoke(builder, sleepValue);
        Object message = builder.getClass().getMethod("build").invoke(builder);
        return (byte[]) message.getClass().getMethod("toByteArray").invoke(message);
    }
}
