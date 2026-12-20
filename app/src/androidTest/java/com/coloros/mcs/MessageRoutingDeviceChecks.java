package com.coloros.mcs;

import android.app.Instrumentation;
import android.content.Context;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.io.File;
import org.json.JSONObject;

/** Local synthetic slots only: never enters the receipt path or changes a real cursor. */
final class MessageRoutingDeviceChecks {
    static void state(Context c, boolean baseline, Bundle out) throws Exception {
        state(c, baseline, out, "message-routing-upgrade-v1.json");
    }
    static void state(Context c, boolean baseline, Bundle out, String filename) throws Exception {
        var file = new File(c.getFilesDir(), filename);
        JSONObject now = SdkFeatureDeviceChecks.snapshot(c);
        File[] states = new File(c.getApplicationInfo().dataDir, "shared_prefs").listFiles();
        if (states != null) for (File state : states) if (state.getName().startsWith("client_registration_"))
            now.put(state.getName(), McsSessionMaterial.hex(java.security.MessageDigest.getInstance("SHA-256")
                    .digest(Files.readAllBytes(state.toPath())), false));
        now.put("session_wanted", c.getSharedPreferences("cn_session_service", 0).getBoolean("wanted", false));
        if (baseline) {
            Files.write(file.toPath(), now.toString().getBytes(StandardCharsets.UTF_8));
            out.putBoolean("baseline_saved", true); return;
        }
        JSONObject before = new JSONObject(Files.readString(file.toPath()));
        boolean same = true;
        for (var keys = before.keys(); keys.hasNext();) {
            String key = keys.next(); if (!key.equals("cursor")) same &= before.get(key).equals(now.opt(key));
        }
        boolean cursor = now.getInt("cursor") >= before.getInt("cursor");
        out.putBoolean("registration_policy_enrollment_guards_and_service_state_preserved", same);
        out.putBoolean("cursor_not_rewound", cursor);
        if (!same || !cursor) throw new IllegalStateException("UPGRADE_STATE");
    }

    static void notifications(Instrumentation test, Bundle out) throws Exception {
        Context c = test.getTargetContext();
        var receipt = c.getSharedPreferences(CnNotificationReceipt.STATE, 0).getAll();
        var before = SdkFeatureDeviceChecks.snapshot(c);
        final int id = 1961911;
        String tag;
        NotificationPublisher.Result first = null, second = null;
        var intents = new java.util.ArrayList<android.app.PendingIntent>();
        try (var m = new McsNotificationMessage()) {
            m.appPackage = "com.heytap.push.demo"; m.notifyId = 0;
            m.clickActionType = 4; m.clickActionActivity = m.appPackage + ".component.activity.InternalActivity";
            m.title = "Framework 槽位合成验收 v1"; m.content = "synthetic-slot-first-v1";
            m.actionParameters = "{\"framework_click_test\":\"slot-first-v1\"}";
            tag = m.notificationTag();
            if (count(test, tag, id) != 0) throw new IllegalStateException("SYNTHETIC_SLOT_ALREADY_PRESENT");
            try {
                out.putString("synthetic_stage", "FIRST_POST");
                intents.add(NotificationClickIntent.create(c, m, tag, id));
                first = CnNotificationReceipt.post(c, m, tag, m.notificationId(id - 4096));
                out.putString("publication_mode", first.mode());
                waitCount(test, tag, id, 1);
                out.putString("synthetic_stage", "REPLACE");
                m.content = "synthetic-slot-replaced-v1";
                m.notifyId = id;
                m.actionParameters = "{\"framework_click_test\":\"slot-replaced-v1\"}";
                intents.add(NotificationClickIntent.create(c, m, tag, id));
                var replacement = CnNotificationReceipt.post(c, m, tag, m.notificationId(2));
                if (!first.equals(replacement)) throw new IllegalStateException("SLOT_PUBLISHER_CHANGED");
                waitCount(test, tag, id, 1);
                out.putString("synthetic_stage", "REPLACEMENT_CONTENT");
                boolean found = false;
                long until = android.os.SystemClock.elapsedRealtime() + 5000;
                while (!found && android.os.SystemClock.elapsedRealtime() < until) {
                    for (var item : c.getSystemService(android.app.NotificationManager.class).getActiveNotifications())
                        if (item.getId() == id && tag.equals(item.getTag()))
                            found = "synthetic-slot-replaced-v1".contentEquals(item.getNotification().extras.getCharSequence(android.app.Notification.EXTRA_TEXT, ""));
                    if (!found) Thread.sleep(50);
                }
                if (!found) throw new IllegalStateException("SLOT_CONTENT_NOT_REPLACED");
                out.putString("synthetic_stage", "OTHER_SLOT_AND_CANCEL");
                m.notifyId = id + 1;
                String other = m.notificationTag();
                intents.add(NotificationClickIntent.create(c, m, other, id + 1));
                second = CnNotificationReceipt.post(c, m, other, m.notificationId(3));
                waitCount(test, other, id + 1, 1);
                NotificationPublisher.cancel(c, first.ownerPackage(), first.mode(), tag, id);
                waitCount(test, tag, id, 0); waitCount(test, other, id + 1, 1);
                out.putBoolean("same_notify_id_replaces_one_slot_and_content", true);
                out.putBoolean("explicit_id_covers_resolved_auto_id", true);
                out.putBoolean("different_notify_id_and_precise_cancel_are_isolated", true);
                out.putString("publication_mode", first.mode());
                out.putBoolean("receipt_state_unchanged", receipt.equals(c.getSharedPreferences(CnNotificationReceipt.STATE, 0).getAll()));
                out.putBoolean("no_cloud_registration_or_test_send", true);
                if (!receipt.equals(c.getSharedPreferences(CnNotificationReceipt.STATE, 0).getAll()))
                    throw new IllegalStateException("RECEIPT_CHANGED");
            } finally {
                if (first != null) NotificationPublisher.cancel(c, first.ownerPackage(), first.mode(), tag, id);
                m.notifyId = id + 1;
                if (second != null) NotificationPublisher.cancel(c, second.ownerPackage(), second.mode(), m.notificationTag(), id + 1);
                for (var intent : intents) intent.cancel();
            }
        }
        out.putString("synthetic_stage", "PROTECTED_STATE");
        if (!before.toString().equals(SdkFeatureDeviceChecks.snapshot(c).toString())) throw new IllegalStateException("PROTECTED_STATE_CHANGED");
        out.putString("synthetic_stage", "COMPLETE");
    }
    private static int count(Instrumentation test, String tag, int id) throws Exception {
        return (int) shell(test, "cmd notification list").lines().filter(s -> s.contains("|" + id + "|" + tag + "|")).count();
    }
    private static void waitCount(Instrumentation test, String tag, int id, int expected) throws Exception {
        long until = android.os.SystemClock.elapsedRealtime() + 5000;
        while (count(test, tag, id) != expected) {
            if (android.os.SystemClock.elapsedRealtime() >= until) throw new IllegalStateException("SLOT_COUNT");
            Thread.sleep(50);
        }
    }
    private static String shell(Instrumentation test, String command) throws Exception {
        try (var fd = test.getUiAutomation().executeShellCommand(command);
             var input = new ParcelFileDescriptor.AutoCloseInputStream(fd)) {
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
