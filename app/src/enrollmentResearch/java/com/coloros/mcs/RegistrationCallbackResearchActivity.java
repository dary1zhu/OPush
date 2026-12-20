package com.coloros.mcs;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.PermissionInfo;
import android.content.pm.ServiceInfo;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Parcel;
import android.os.SystemClock;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import dalvik.system.DexClassLoader;
import java.io.File;
import java.lang.reflect.Method;

/** Local callback only, for one pinned client and an already accepted real cloud result. */
public final class RegistrationCallbackResearchActivity extends Activity {
    private TextView status;
    private Button send;
    private Bundle request;
    private Method encrypt;
    private boolean aes, bound, destroyed, dispatching;
    private long preparedAt;

    /** Service-side one-shot delivery for a fresh, already accepted app registration. */
    static void deliverFromService(Context context, Bundle input) {
        new Thread(() -> {
            Intent encoded = null;
            String result = "CALLBACK_DISPATCH_FAILED";
            String failure = "none";
            try {
                String appPackage = input.getString("appPackage", "");
                context.getPackageManager().getPackageInfo(appPackage, 0);
                if (!ClientRegistrationStore.accepted(context, appPackage)) throw new IllegalStateException();
                String registration = ClientRegistrationStore.registrationId(context, appPackage);
                if ("release".equals(BuildConfig.BUILD_TYPE)) {
                    try {
                        Class.forName("com.coloros.mcs.RootNotificationDelegation")
                                .getMethod("onRegistered", Context.class, String.class).invoke(null, context, appPackage);
                    } catch (ReflectiveOperationException ignored) { }
                }
                ClassLoader runtime = AppRegistrationResearchActivity.loadRuntime(context);
                boolean aes = (Boolean) runtime.loadClass("pa.c").getMethod("A", Context.class, String.class)
                        .invoke(null, context, appPackage);
                Method encrypt = runtime.loadClass("com.heytap.mcs.cipher.CryptoUtil")
                        .getMethod("sdkEncrypt", String.class, boolean.class);
                encoded = RegistrationCallbackFrame.encode(context, input, registration, (value, mode) -> (String) encrypt.invoke(null, value, mode), aes);
                ComponentName component = RegistrationCallbackDelivery.start(context, encoded);
                if (component == null || !input.getString("appPackage", "")
                        .equals(component.getPackageName())) throw new IllegalStateException();
                result = "CALLBACK_DISPATCHED";
            } catch (Exception | LinkageError e) {
                Throwable cause = e;
                for (int i = 0; i < 6 && cause.getCause() != null; i++) cause = cause.getCause();
                failure = cause.getClass().getSimpleName();
            } finally {
                if (encoded != null) encoded.replaceExtras((Bundle) null);
                input.clear();
                ServiceEventLog.record(context, result);
                context.getSharedPreferences("registration_callback_delivery", Context.MODE_PRIVATE).edit().clear()
                        .putString("result", result).putString("failure_class", failure)
                        .putBoolean("component_start_accepted", "CALLBACK_DISPATCHED".equals(result))
                        .putBoolean("sdk_acceptance_verified", false).putBoolean("cloud_registration_repeated", false)
                        .putBoolean("test_message_sent", false).putBoolean("started_sender_authenticated", false).commit();
            }
        }, "callback-service-delivery").start();
    }
    private final ServiceConnection bridge = new ServiceConnection() {
        @Override public void onServiceConnected(ComponentName name, IBinder binder) {
            Parcel data = Parcel.obtain(), reply = Parcel.obtain();
            try {
                data.writeInterfaceToken(RegistrationRequestBridge.DESCRIPTOR);
                if (!binder.transact(1, data, reply, 0)) throw new IllegalStateException();
                reply.readException();
                request = SdkRegistrationResearch.checkedRequest(reply.readBundle(getClassLoader()));
                new Thread(() -> prepare(), "callback-offline-preflight").start();
            } catch (Exception e) {
                status.setText("No fresh request. Open the provider and cold-start NotifyMe, then reopen.");
            } finally {
                data.recycle(); reply.recycle();
                if (bound) { unbindService(this); bound = false; }
            }
        }
        @Override public void onServiceDisconnected(ComponentName name) { }
    };

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        status = new TextView(this);
        status.setText("Offline callback preflight. No cloud registration or message sending.");
        layout.addView(status);
        send = new Button(this);
        send.setText("Deliver saved real registration result to NotifyMe once");
        send.setEnabled(false);
        send.setFilterTouchesWhenObscured(true);
        send.setOnClickListener(v -> dispatch());
        layout.addView(send);
        setContentView(layout);
        SharedPreferences report = getSharedPreferences("registration_callback_delivery", MODE_PRIVATE);
        if (report.contains("result")) {
            // Recheck updated client code with synthetic data without reopening the delivery guard.
            request = new Bundle();
            request.putString("appPackage", SdkRegistrationResearch.CLIENT);
            new Thread(() -> prepare(), "callback-offline-preflight").start();
            return;
        }
        try {
            requireReadyState();
            Intent intent = new Intent().setComponent(new ComponentName("com.coloros.mcs",
                    "com.coloros.mcs.RegistrationRequestBridge"));
            bound = bindService(intent, bridge, Context.BIND_AUTO_CREATE);
            if (!bound) status.setText("Research bridge unavailable.");
        } catch (Exception e) { status.setText("Saved success or callback permission unavailable."); }
    }

    private void requireReadyState() throws Exception {
        SdkRegistrationResearch.verifiedClient(this);
        SharedPreferences cloud = getSharedPreferences("app_registration_cloud", MODE_PRIVATE);
        SharedPreferences saved = getSharedPreferences("app_registration_state", MODE_PRIVATE);
        if (!"APP_REGISTRATION_ACCEPTED".equals(cloud.getString("result", ""))
                || !SdkRegistrationResearch.CLIENT.equals(saved.getString("client_package", ""))
                || !AppRegistrationResponse.validId(saved.getString("registration_id", "")))
            throw new IllegalStateException();
        PackageManager pm = getPackageManager();
        PermissionInfo permission = pm.getPermissionInfo(RegistrationCallbackFrame.PERMISSION, 0);
        if (!"com.coloros.mcs".equals(permission.packageName)
                || (permission.protectionLevel & PermissionInfo.PROTECTION_MASK_BASE) != PermissionInfo.PROTECTION_SIGNATURE
                || pm.checkSignatures("com.coloros.mcs", getPackageName()) != PackageManager.SIGNATURE_MATCH
                || checkSelfPermission(RegistrationCallbackFrame.PERMISSION) != PackageManager.PERMISSION_GRANTED)
            throw new SecurityException();
        ServiceInfo service = pm.getServiceInfo(new ComponentName(SdkRegistrationResearch.CLIENT,
                RegistrationCallbackFrame.SERVICE), 0);
        if (!service.exported || !service.enabled || !RegistrationCallbackFrame.PERMISSION.equals(service.permission))
            throw new SecurityException();
    }

    private void prepare() {
        String stage = "PRECONDITIONS", failure = "none", site = "none";
        boolean complete = false;
        long clientVersion = 0;
        try {
            requireReadyState();
            stage = "PINNED_CLIENT_CODE";
            android.content.pm.PackageInfo client = SdkRegistrationResearch.verifiedClient(this);
            clientVersion = SdkRegistrationResearch.clientVersion(client);
            String[] profile = SdkRegistrationResearch.clientProfile(clientVersion);
            File clientApk = new File(client.applicationInfo.sourceDir);
            RuntimeInputsProbeActivity.requireSample(clientApk, 64L * 1024 * 1024,
                    profile[0]);
            ClassLoader sdk = new DexClassLoader(clientApk.getAbsolutePath(),
                    getCodeCacheDir().getAbsolutePath(), null, getClassLoader());
            sdk.loadClass(profile[1]).getMethod("f", boolean.class).invoke(null, false);
            stage = "MCS_RUNTIME";
            ClassLoader runtime = AppRegistrationResearchActivity.loadRuntime(this);
            aes = (Boolean) runtime.loadClass("pa.c").getMethod("A", Context.class, String.class)
                    .invoke(null, this, SdkRegistrationResearch.CLIENT);
            encrypt = runtime.loadClass("com.heytap.mcs.cipher.CryptoUtil")
                    .getMethod("sdkEncrypt", String.class, boolean.class);
            stage = "SYNTHETIC_CALLBACK_ROUNDTRIP";
            Bundle fixture = new Bundle();
            fixture.putInt("type", 12289);
            fixture.putInt("userIdentifier", 0);
            fixture.putString("appPackage", SdkRegistrationResearch.CLIENT);
            fixture.putString("sdkVersion", "3.7.1");
            fixture.putString("extra", "{}");
            fixture.putString("appKey", "synthetic-callback-key");
            fixture.putString("appSecret", "synthetic-callback-secret");
            Intent encoded = RegistrationCallbackFrame.encode(fixture, "synthetic-callback-regid", (value, mode) -> (String) encrypt.invoke(null, value, mode), aes);
            Method decrypt = sdk.loadClass(profile[2]).getMethod("f", String.class);
            for (String field : new String[]{"type", "command", "code", "content", "appPackage", "appKey", "appSecret"}) {
                String expected = "type".equals(field) ? "4105" : "command".equals(field) ? "12289"
                        : "code".equals(field) ? "0" : "content".equals(field) ? "synthetic-callback-regid"
                        : fixture.getString(field);
                if (!expected.equals(decrypt.invoke(null, encoded.getStringExtra(field))))
                    throw new IllegalStateException();
            }
            Class<?> parser = sdk.loadClass(profile[3]);
            Object model = parser.getMethod("d", Intent.class, int.class)
                    .invoke(parser.getConstructor().newInstance(), encoded, 4105);
            if (model == null || !Integer.valueOf(12289).equals(model.getClass().getMethod("f").invoke(model))
                    || !Integer.valueOf(0).equals(model.getClass().getMethod("j").invoke(model))
                    || !"synthetic-callback-regid".equals(model.getClass().getMethod("h").invoke(model))
                    || !SdkRegistrationResearch.CLIENT.equals(model.getClass().getMethod("m").invoke(model)))
                throw new IllegalStateException();
            fixture.clear(); encoded.replaceExtras((Bundle) null);
            preparedAt = SystemClock.elapsedRealtime();
            complete = true;
        } catch (Exception | LinkageError e) {
            Throwable cause = e;
            for (int i = 0; i < 6 && cause.getCause() != null; i++) cause = cause.getCause();
            failure = cause.getClass().getSimpleName();
            if (cause.getStackTrace().length > 0)
                site = cause.getStackTrace()[0].getClassName() + "." + cause.getStackTrace()[0].getMethodName();
        }
        getSharedPreferences("registration_callback_preflight", MODE_PRIVATE).edit().clear()
                .putString("result", complete ? "CALLBACK_PREFLIGHT_COMPLETE" : "CALLBACK_PREFLIGHT_FAILED")
                .putString("stage", stage).putString("failure_class", failure).putString("failure_site", site)
                .putLong("client_version_code", clientVersion)
                .putBoolean("aes_selected", aes).putBoolean("synthetic_roundtrip_matches", complete)
                .putBoolean("network_request_sent", false).putBoolean("callback_sent", false)
                .putBoolean("started_sender_authenticated", false).commit();
        boolean ready = complete;
        runOnUiThread(() -> {
            if (!destroyed) {
                boolean consumed = getSharedPreferences("registration_callback_delivery", MODE_PRIVATE)
                        .contains("result");
                status.setText(ready ? (consumed
                        ? "Synthetic roundtrip passed. Previous delivery guard remains consumed."
                        : "Synthetic roundtrip passed. Saved real result is ready for manual delivery.")
                        : "Offline callback preflight failed; see sanitized report.");
                send.setEnabled(ready && !consumed);
            } else if (request != null) request.clear();
        });
    }

    private void dispatch() {
        send.setEnabled(false);
        SharedPreferences report = getSharedPreferences("registration_callback_delivery", MODE_PRIVATE);
        if (report.contains("result")) return;
        Intent encoded;
        try {
            requireReadyState();
            if (encrypt == null || request == null || SystemClock.elapsedRealtime() - preparedAt > 120000)
                throw new IllegalStateException();
            encoded = RegistrationCallbackFrame.encode(request,
                    getSharedPreferences("app_registration_state", MODE_PRIVATE).getString("registration_id", ""),
                    (value, mode) -> (String) encrypt.invoke(null, value, mode), aes);
            if (!report.edit().putString("result", "RUNNING").commit()) throw new IllegalStateException();
            Intent launcher = getPackageManager().getLaunchIntentForPackage(SdkRegistrationResearch.CLIENT);
            if (launcher == null) throw new IllegalStateException();
            SdkRegistrationResearch.configureLauncher(launcher,
                    SdkRegistrationResearch.clientVersion(SdkRegistrationResearch.verifiedClient(this)));
            startActivity(launcher);
            dispatching = true;
        } catch (Exception | LinkageError e) { status.setText("Local callback precondition failed. No delivery."); return; }
        // shortcut: foreground-client experiment only; background delivery needs separate verification.
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            boolean started = false;
            String failure = "none";
            try {
                requireReadyState();
                ComponentName component = startService(encoded);
                started = new ComponentName(SdkRegistrationResearch.CLIENT, RegistrationCallbackFrame.SERVICE).equals(component);
            } catch (RuntimeException e) { failure = e.getClass().getSimpleName(); }
            catch (Exception e) { failure = e.getClass().getSimpleName(); }
            finally {
                encoded.replaceExtras((Bundle) null);
                if (request != null) request.clear();
                report.edit().clear().putString("result", started ? "CALLBACK_DISPATCHED" : "CALLBACK_DISPATCH_FAILED")
                        .putString("failure_class", failure).putBoolean("component_start_accepted", started)
                        .putBoolean("sdk_acceptance_verified", false).putBoolean("cloud_registration_repeated", false)
                        .putBoolean("test_message_sent", false).putBoolean("started_sender_authenticated", false).commit();
                status.setText(started ? "Callback dispatch accepted. SDK acceptance still needs verification."
                        : "Callback dispatch failed; see sanitized report.");
            }
        }, 1000);
    }

    @Override public void onDestroy() {
        destroyed = true;
        if (bound) { unbindService(bridge); bound = false; }
        if (!dispatching && request != null) request.clear();
        super.onDestroy();
    }
}
