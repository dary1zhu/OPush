package com.coloros.mcs;

import android.content.Context;
import android.os.Bundle;
import org.json.JSONObject;
import java.io.File;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.nio.charset.StandardCharsets;

/** Explicit local acceptance modes; synthetic tests never register or send cloud messages. */
final class SdkFeatureDeviceChecks {
    static void state(Context c, boolean baseline, Bundle result) throws Exception {
        File file = new File(c.getFilesDir(), "sdk-feature-baseline-v1.json");
        JSONObject now = snapshot(c);
        if (baseline) {
            Files.write(file.toPath(), now.toString().getBytes(StandardCharsets.UTF_8));
            result.putBoolean("baseline_saved", true);
        } else {
            JSONObject before = new JSONObject(Files.readString(file.toPath()));
            var keys = before.keys(); boolean equal = true;
            while (keys.hasNext()) { String key = keys.next(); if (!key.equals("cursor")) equal &= before.get(key).equals(now.opt(key)); }
            result.putBoolean("registration_enrollment_guards_and_stop_state_preserved", equal);
            result.putBoolean("cursor_not_rewound", now.getInt("cursor") >= before.getInt("cursor"));
            if (!equal || now.getInt("cursor") < before.getInt("cursor")) throw new IllegalStateException("UPGRADE_STATE");
        }
    }
    static JSONObject snapshot(Context c) throws Exception {
        JSONObject j = new JSONObject().put("enabled", c.getSharedPreferences("release_service", 0).getBoolean("enabled", true))
                .put("cursor", c.getSharedPreferences("cn_notification_receipt", 0).getInt("cursor", -1));
        File[] files = new File(c.getApplicationInfo().dataDir, "shared_prefs").listFiles();
        if (files != null) for (File f : files) {
            String name = f.getName().replaceFirst("\\.xml$", "");
            var s = c.getSharedPreferences(name, 0);
            if (name.startsWith("client_registration_")) j.put(name, digest(s.getString("registration_id", "")));
            if (name.equals("enrollment_state") || name.startsWith("release_enrollment_attempt_")
                    || name.contains("experiment") || name.contains("guard")) j.put(name, digest(Files.readAllBytes(f.toPath())));
        }
        return j;
    }
    static void features(Context c, Bundle result) throws Exception {
        String app = c.getPackageName(), trace = "sdk-features-" + java.util.UUID.randomUUID();
        Bundle b = new Bundle(); b.putInt("type", 12289); b.putString("appPackage", app);
        b.putString("appKey", "synthetic"); b.putString("appSecret", "synthetic"); b.putString("extra", "{}");
        b.putString("registerID", "synthetic"); b.putString("sdkVersion", "3.7.0");
        SdkRequest r = new SdkRequest(b);
        var s = ClientRegistrationStore.state(c, app);
        if (s.contains("registration_id")) throw new IllegalStateException("SYNTHETIC_PARTITION_IN_USE");
        try {
            s.edit().putString("result", "APP_REGISTRATION_ACCEPTED").putString("registration_id", "synthetic")
                    .putString("credential_fingerprint", r.credentialFingerprint()).putString("signer", r.signer(c)).commit();
            for (int cmd : new int[]{12299, 12306, 12300, 12317, 12318, 12316, 12307, 12308, 12298}) {
                b.putInt("type", cmd);
                b.putString("params", cmd == 12298 ? "{\"weekDays\":\"1&2&3&4&5&6&7&\",\"startHour\":0,\"startMin\":0,\"endHour\":23,\"endMin\":59}" : "5");
                SdkCommandDispatcher.handle(c, b, android.os.Process.myUid());
                if (c.getSharedPreferences("sdk_command_result", 0).getInt("command", 0) != cmd)
                    throw new IllegalStateException("SDK_COMMAND_" + cmd);
            }
            result.putBoolean("synthetic_state_commands_pass", true);
            java.util.Set<Integer> callbacks = java.util.concurrent.ConcurrentHashMap.newKeySet();
            android.os.Binder callback = new android.os.Binder() {
                @Override protected boolean onTransact(int code, android.os.Parcel data, android.os.Parcel reply, int flags) {
                    data.enforceInterface("com.heytap.mcs.liquid.service.download.result.ILiquidCallback");
                    data.readString();
                    if (code == 1 || code == 2 || code == 6) data.readInt();
                    if (code == 6) data.readInt();
                    callbacks.add(code); reply.writeNoException(); return true;
                }
            };
            LiquidTasks.update(c, app, 2, app, trace, 1, "Framework 合成验收任务", null, null, 25, callback);
            if (!LiquidTasks.query(c, app).contains(trace)) throw new IllegalStateException("LIQUID_QUERY");
            verifyBinderQuery(c, app, trace);
            result.putBoolean("liquid_binder_query_contract", true);
            var notifications = c.getSystemService(android.app.NotificationManager.class).getActiveNotifications();
            android.app.Notification notification = null;
            for (var item : notifications) if (item.getTag() != null && item.getTag().startsWith("liquid:")) notification = item.getNotification();
            if (notification == null) throw new IllegalStateException("LIQUID_NOTIFICATION");
            notification.actions[0].actionIntent.send(); waitCallback(callbacks, 3);
            LiquidTasks.update(c, app, 2, app, trace, 2, "Framework 合成暂停", null, null, 25, callback);
            long resumeUntil = android.os.SystemClock.elapsedRealtime() + 4000;
            boolean resumed = false;
            while (!resumed && android.os.SystemClock.elapsedRealtime() < resumeUntil) {
                for (var item : c.getSystemService(android.app.NotificationManager.class).getActiveNotifications())
                    if (item.getTag() != null && item.getTag().equals("liquid:" + SdkRequest.hash(app + "\u0000" + trace))
                            && "恢复".contentEquals(item.getNotification().actions[0].title)) {
                        item.getNotification().actions[0].actionIntent.send(); resumed = true;
                    }
                if (!resumed) Thread.sleep(25);
            }
            waitCallback(callbacks, 4);
            result.putBoolean("live_update_notification_posted", true);
            if (android.os.Build.VERSION.SDK_INT >= 36) {
                result.putBoolean("live_update_promotable", notification.hasPromotableCharacteristics());
                result.putBoolean("live_update_promoted", (notification.flags & android.app.Notification.FLAG_PROMOTED_ONGOING) != 0);
                result.putBoolean("live_update_user_permission", c.getSystemService(android.app.NotificationManager.class).canPostPromotedNotifications());
            }
            LiquidTasks.update(c, app, 2, app, trace, 8, "Framework 合成验收完成", null, null, 100, callback);
            if (LiquidTasks.query(c, app).contains(trace)) throw new IllegalStateException("LIQUID_TERMINAL");
            NotificationLedger.cancel(c, app, "", null);
            waitCallback(callbacks, 1); waitCallback(callbacks, 5);
            result.putBoolean("live_update_show_pause_resume_dismiss_callbacks", true);
            result.putBoolean("live_update_terminal_and_cancel_pass", true);
            result.putBoolean("no_cloud_registration_or_test_send", true);
        } finally {
            s.edit().clear().commit();
            b.clear(); r.fields.clear();
        }
    }
    static void waitCallback(java.util.Set<Integer> callbacks, int code) throws Exception {
        long until = android.os.SystemClock.elapsedRealtime() + 4000;
        while (!callbacks.contains(code) && android.os.SystemClock.elapsedRealtime() < until) Thread.sleep(25);
        if (!callbacks.contains(code)) throw new IllegalStateException("LIQUID_CALLBACK_" + code);
    }
    static void verifyBinderQuery(Context c, String app, String trace) throws Exception {
        java.util.concurrent.CountDownLatch ready = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.atomic.AtomicReference<android.os.IBinder> endpoint = new java.util.concurrent.atomic.AtomicReference<>();
        android.content.ServiceConnection connection = new android.content.ServiceConnection() {
            @Override public void onServiceConnected(android.content.ComponentName name, android.os.IBinder binder) { endpoint.set(binder); ready.countDown(); }
            @Override public void onServiceDisconnected(android.content.ComponentName name) { endpoint.set(null); }
        };
        if (!c.bindService(new android.content.Intent(c, LiquidService.class), connection, Context.BIND_AUTO_CREATE))
            throw new IllegalStateException("LIQUID_BIND");
        try {
            if (!ready.await(4, java.util.concurrent.TimeUnit.SECONDS)) throw new IllegalStateException("LIQUID_BIND_TIMEOUT");
            android.os.Parcel data = android.os.Parcel.obtain(), reply = android.os.Parcel.obtain();
            try {
                data.writeInterfaceToken("com.heytap.mcs.liquid.service.download.ILiquidApiService"); data.writeString(app);
                endpoint.get().transact(2, data, reply, 0); reply.readException();
                if (!reply.createStringArrayList().contains(trace)) throw new IllegalStateException("LIQUID_BINDER_QUERY");
            } finally { data.recycle(); reply.recycle(); }
        } finally { c.unbindService(connection); }
    }
    static String digest(String text) throws Exception { return digest(text.getBytes(StandardCharsets.UTF_8)); }
    static String digest(byte[] value) throws Exception {
        byte[] hash = MessageDigest.getInstance("SHA-256").digest(value);
        StringBuilder hex = new StringBuilder(); for (byte v : hash) hex.append(String.format(java.util.Locale.ROOT, "%02x", v & 255));
        return hex.toString();
    }
}
