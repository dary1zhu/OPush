package com.coloros.mcs;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;

/** User-started foreground lifetime for legacy SDK clients that call startService. */
public final class CompatibilityService extends Service {
    private static final String CHANNEL = "mcs_compatibility";
    static final int NOTIFICATION_ID = 1;
    private static final boolean RELEASE = "release".equals(BuildConfig.BUILD_TYPE);
    private static final String RUNNING = "推送服务运行中";
    private static CompatibilityService endpoint;
    private static Service session;
    private static String status = RUNNING;

    @Override public void onCreate() {
        super.onCreate();
        if (RELEASE) endpoint = this;
        showForeground(this, NOTIFICATION_ID,
                RELEASE ? getString(R.string.opush_name) : "MCS compatibility service running",
                RELEASE ? status : "Keeps this app active for MCS compatibility testing.");
    }

    @Override public void onDestroy() {
        if (endpoint == this) endpoint = null;
        super.onDestroy();
    }

    static void startSession(Service service) {
        if (!RELEASE) {
            showForeground(service, 2, "CN push session running",
                    "Maintains the registered CN connection. Open the app to stop.");
            return;
        }
        session = service;
        status = RUNNING;
        showForeground(service, NOTIFICATION_ID, service.getString(R.string.opush_name), status);
    }

    static void setConnected(Service service, boolean connected) {
        if (!RELEASE) return;
        new android.os.Handler(service.getMainLooper()).post(() -> {
            if (service == session) {
                update(service, connected ? RUNNING + " · 已连接" : RUNNING + " · 正在重连");
            }
        });
    }

    static void endSession(Service service) {
        if (service != session) return;
        session = null;
        status = RUNNING;
        if (endpoint != null) publish(endpoint, RUNNING);
    }

    private static void update(Service service, String text) {
        if (status.equals(text)) return;
        status = text;
        publish(service, text);
    }

    private static void publish(Service service, String text) {
        if (!service.getSharedPreferences("release_service", MODE_PRIVATE).getBoolean("enabled", true)) return;
        Notification notification = build(service, service.getString(R.string.opush_name), text);
        if (notification != null) {
            service.getSystemService(NotificationManager.class).notify(NOTIFICATION_ID, notification);
        }
    }

    private static void showForeground(Service service, int id, String title, String text) {
        NotificationManager manager = service.getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel(CHANNEL,
                "MCS compatibility service", NotificationManager.IMPORTANCE_LOW));
        Notification notification = build(service, title, text);
        if (notification == null) { service.stopSelf(); return; }
        if (Build.VERSION.SDK_INT >= 34) {
            service.startForeground(id, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            service.startForeground(id, notification);
        }
    }

    private static Notification build(Service service, String title, String text) {
        Intent launcher = service.getPackageManager().getLaunchIntentForPackage(service.getPackageName());
        if (launcher == null) return null;
        PendingIntent open = PendingIntent.getActivity(service, 0, launcher,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        return new Notification.Builder(service, CHANNEL)
                .setSmallIcon(R.drawable.ic_push_notification)
                .setContentTitle(title)
                .setContentText(text)
                .setContentIntent(open).setOnlyAlertOnce(true).setOngoing(true).build();
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if ("release".equals(BuildConfig.BUILD_TYPE)) {
            if (!getSharedPreferences("release_service", MODE_PRIVATE).getBoolean("enabled", true)) {
                stopSelf();
                return START_NOT_STICKY;
            }
            return START_STICKY;
        }
        return START_NOT_STICKY;
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}
