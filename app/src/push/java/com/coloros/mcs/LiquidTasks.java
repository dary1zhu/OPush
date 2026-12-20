package com.coloros.mcs;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.IBinder;
import android.os.Parcel;
import org.json.JSONObject;
import java.util.HashMap;
import java.util.ArrayList;
import java.util.List;

final class LiquidTasks {
    static final String STATE = "liquid_tasks", CHANNEL = "mcs_live_updates";
    private static final String CALLBACK = "com.heytap.mcs.liquid.service.download.result.ILiquidCallback";
    private static final HashMap<String, IBinder> CALLBACKS = new HashMap<>();
    private static final java.util.concurrent.ThreadPoolExecutor EVENTS = new java.util.concurrent.ThreadPoolExecutor(1, 1,
            0, java.util.concurrent.TimeUnit.SECONDS, new java.util.concurrent.ArrayBlockingQueue<>(128),
            r -> new Thread(r, "liquid-callbacks"), new java.util.concurrent.ThreadPoolExecutor.DiscardPolicy());

    record Action(int type, String activity, String url, String params, String target) {
        static Action read(Parcel p) {
            if (p.readInt() == 0) return null;
            return new Action(p.readInt(), bounded(p.readString(), 4096), bounded(p.readString(), 8192),
                    bounded(p.readString(), 16384), bounded(p.readString(), 255));
        }
        JSONObject json() throws Exception {
            return new JSONObject().put("type", type).put("activity", activity).put("url", url).put("params", params).put("target", target);
        }
    }
    static String bounded(String value, int max) {
        if (value == null) return "";
        if (value.length() > max || !java.nio.charset.StandardCharsets.UTF_8.newEncoder().canEncode(value))
            throw new IllegalArgumentException("LIQUID_FIELD");
        return value;
    }
    static String identity(Context c, String app) throws Exception {
        android.os.Bundle b = new android.os.Bundle(); b.putInt("type", 12322); b.putString("appPackage", app);
        return new SdkRequest(b).signer(c);
    }
    static synchronized List<String> query(Context c, String app) throws Exception {
        List<String> values = new ArrayList<>();
        JSONObject tasks = new JSONObject(c.getSharedPreferences(STATE, 0).getString("tasks", "{}"));
        var keys = tasks.keys(); String signer = identity(c, app);
        while (keys.hasNext()) {
            JSONObject task = tasks.getJSONObject(keys.next());
            if (app.equals(task.getString("app")) && signer.equals(task.getString("signer"))
                    && task.getBoolean("active") && !task.optBoolean("dismissed", false))
                values.add(task.getString("trace"));
        }
        return values;
    }

    static synchronized void update(Context c, String app, int loading, String target, String trace, int status,
            String description, Action action, Action manager, int percent, IBinder callback) throws Exception {
        bounded(app, 255); bounded(target, 255); bounded(trace, 4096); bounded(description, 4096);
        int error = trace == null || trace.isEmpty() ? 2 : description == null || description.isEmpty() ? 17
                : loading != 1 && loading != 2 ? 8 : status < 0 || status > 8 ? 42 : percent < 0 || percent > 100 ? 22 : 0;
        if (error != 0) { callback(callback, 6, trace == null ? "" : trace, error, status); return; }
        String key = SdkRequest.hash(app + "\u0000" + trace), signer = identity(c, app);
        var state = c.getSharedPreferences(STATE, 0);
        JSONObject tasks = new JSONObject(state.getString("tasks", "{}"));
        JSONObject previous = tasks.optJSONObject(key);
        if (previous != null && !signer.equals(previous.getString("signer"))) throw new SecurityException("SIGNER_CHANGED");
        if (previous == null && tasks.length() >= 4096) { callback(callback, 6, trace, 34, status); return; }
        boolean active = status == 0 || status == 1 || status == 2 || status == 7;
        JSONObject task = new JSONObject().put("app", app).put("trace", trace).put("target", target == null ? "" : target)
                .put("signer", signer).put("status", status).put("percent", percent).put("active", active)
                .put("nonce", previous == null ? java.util.UUID.randomUUID().toString() : previous.getString("nonce"))
                .put("dismissed", previous != null && previous.optBoolean("dismissed", false));
        if (action != null) task.put("action", action.json());
        if (manager != null) task.put("manager", manager.json());
        if (callback != null) CALLBACKS.put(key, callback);
        if (task.getBoolean("dismissed")) {
            task.put("active", false);
            tasks.put(key, task); save(c, tasks); return;
        }
        String label = c.getPackageManager().getApplicationLabel(c.getPackageManager().getApplicationInfo(app, 0)).toString();
        try {
            String ownerCandidate = app;
            if (Build.VERSION.SDK_INT >= 36 && c.getPackageManager().checkPermission(
                    "android.permission.POST_PROMOTED_NOTIFICATIONS", app) != android.content.pm.PackageManager.PERMISSION_GRANTED)
                ownerCandidate = c.getPackageName();
            NotificationPublisher.Result result = NotificationPublisher.post(c, ownerCandidate, CHANNEL, "实时任务", "liquid:" + key, 5,
                    (render, channel) -> build(c, render, channel, key, task, label, description));
            task.put("owner", result.ownerPackage()).put("mode", result.mode());
            tasks.put(key, task); save(c, tasks);
            synchronized (NotificationLedger.LOCK) {
                var edit = c.getSharedPreferences(NotificationLedger.STATE, 0).edit();
                NotificationLedger.append(c, edit, NotificationLedger.entry(app, "", trace, "liquid:" + key, 5, result));
                if (!edit.commit()) throw new IllegalStateException("LEDGER_COMMIT");
            }
            // onShow means a notification was posted, not that SystemUI promoted it.
            callback(callback, 1, trace, -1, 0);
        } catch (Exception failure) { callback(callback, 6, trace, 24, status); }
    }

    static synchronized void cancelled(Context c, String key) throws Exception {
        JSONObject tasks = new JSONObject(c.getSharedPreferences(STATE, 0).getString("tasks", "{}"));
        JSONObject task = tasks.optJSONObject(key);
        if (task == null) return;
        task.put("active", false).put("dismissed", true); save(c, tasks);
        callback(CALLBACKS.remove(key), 5, task.getString("trace"), 0, 0);
    }

    static Notification build(Context app, Context render, String channel, String key, JSONObject task, String label, String description) {
        int status = task.optInt("status"), percent = task.optInt("percent"); boolean active = task.optBoolean("active");
        String state = switch (status) { case 2 -> "已暂停"; case 3, 4 -> "失败"; case 5, 8 -> "已完成"; case 6 -> "已取消"; case 7 -> "安装中"; default -> percent + "%"; };
        Notification.Builder builder = new Notification.Builder(render, channel).setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle(label + " · " + state).setContentText(description).setOngoing(active).setOnlyAlertOnce(true)
                .setContentIntent(action(app, key, task, "click")).setDeleteIntent(action(app, key, task, "dismiss"));
        if (active) {
            builder.setProgress(100, percent, status == 7);
            builder.addAction(new Notification.Action.Builder(null, status == 2 ? "恢复" : "暂停",
                    action(app, key, task, status == 2 ? "resume" : "pause")).build());
            if (Build.VERSION.SDK_INT >= 36) builder.setStyle(new Notification.ProgressStyle().setProgress(percent)
                    .setProgressSegments(java.util.List.of(new Notification.ProgressStyle.Segment(100))));
            if (Build.VERSION.SDK_INT >= 36 && Build.VERSION.SDK_INT_FULL >= Build.VERSION_CODES_FULL.BAKLAVA_1)
                builder.setRequestPromotedOngoing(true).setShortCriticalText(state);
        } else builder.setAutoCancel(true);
        return builder.build();
    }
    private static PendingIntent action(Context c, String key, JSONObject task, String action) {
        Intent i = new Intent(c, LiquidActionReceiver.class).setAction(action)
                .setData(Uri.parse("opush-liquid://task/" + key + "/" + action)).putExtra("key", key).putExtra("nonce", task.optString("nonce"));
        if (action.equals("click")) {
            i.setClass(c, LiquidActionActivity.class);
            return PendingIntent.getActivity(c, 0, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        }
        return PendingIntent.getBroadcast(c, 0, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
    static synchronized void action(Context c, Intent intent) throws Exception {
        String key = intent.getStringExtra("key");
        JSONObject tasks = new JSONObject(c.getSharedPreferences(STATE, 0).getString("tasks", "{}"));
        JSONObject task = tasks.optJSONObject(key);
        if (task == null || !task.getString("nonce").equals(intent.getStringExtra("nonce"))
                || !task.getString("signer").equals(identity(c, task.getString("app")))) return;
        String kind = intent.getAction(), trace = task.getString("trace");
        int code = switch (kind) { case "click" -> 2; case "pause" -> 3; case "resume" -> 4; case "dismiss" -> 5; default -> 0; };
        if (code == 0) return;
        if (task.optBoolean("dismissed") || ((code == 3 || code == 4) && !task.optBoolean("active"))) return;
        if (code == 5) { task.put("active", false).put("dismissed", true); save(c, tasks); }
        callback(CALLBACKS.get(key), code, trace, 0, 0);
        if (code == 5 || (code == 2 && !task.optBoolean("active"))) CALLBACKS.remove(key);
        if (code == 2) open(c, task);
    }
    private static void open(Context c, JSONObject task) throws Exception {
        String app = task.getString("app"); JSONObject a = task.optJSONObject("action");
        Intent i = c.getPackageManager().getLaunchIntentForPackage(app);
        if (a != null) {
            String target = a.optString("target", app); if (target.isEmpty()) target = app;
            if (!app.equals(target)) throw new SecurityException("ACTION_TARGET");
            switch (a.optInt("type")) {
                case 1 -> i = new Intent(a.getString("activity")).setPackage(app);
                case 4 -> i = new Intent().setClassName(app, a.getString("activity"));
                case 2, 5 -> i = new Intent(Intent.ACTION_VIEW, Uri.parse(a.getString("url"))).setPackage(app);
                case 20 -> { i = Intent.parseUri(a.getString("url"), Intent.URI_INTENT_SCHEME); i.setSelector(null); i.setPackage(app); if (i.getComponent() != null && !app.equals(i.getComponent().getPackageName())) throw new SecurityException("ACTION_TARGET"); }
                default -> { }
            }
        }
        if (i != null) c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }
    private static void save(Context c, JSONObject tasks) {
        if (!c.getSharedPreferences(STATE, 0).edit().putString("tasks", tasks.toString()).commit()) throw new IllegalStateException("LIQUID_STATE");
    }
    static void callback(IBinder binder, int code, String trace, int value, int status) {
        if (binder == null) return;
        EVENTS.execute(() -> {
            Parcel data = Parcel.obtain(), reply = Parcel.obtain();
            try {
                data.writeInterfaceToken(CALLBACK); data.writeString(trace);
                if (code == 1 || code == 2 || code == 6) data.writeInt(value);
                if (code == 6) data.writeInt(status);
                if (binder.transact(code, data, reply, 0)) reply.readException();
            } catch (Exception ignored) { }
            finally { data.recycle(); reply.recycle(); }
        });
    }
}
