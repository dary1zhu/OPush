package com.coloros.mcs;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.provider.Settings;

final class NotificationSettings {
    static Intent intent(Context c, String app, String mini) throws Exception {
        String label = c.getPackageManager().getApplicationLabel(c.getPackageManager().getApplicationInfo(app, 0)).toString();
        Intent oplus = new Intent("com.oplus.notificationmanager.app.detail").setPackage("com.oplus.notificationmanager")
                .putExtra("small_app", !mini.isEmpty()).putExtra("pkg_name", mini.isEmpty() ? app : mini)
                .putExtra("app_name", mini.isEmpty() ? label : mini).putExtra("small_app_package", mini)
                .putExtra("small_app_name", mini).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (c.getPackageManager().resolveActivity(oplus, 0) != null) return oplus;
        return new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, app)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }
    static void open(Context c, String app, String mini) throws Exception {
        Intent settings = intent(c, app, mini);
        // Android may silently block a background activity start; always offer a user-initiated path.
        try { c.startActivity(settings); } catch (RuntimeException denied) { ServiceEventLog.record(c, "SDK_SETTINGS_USER_ACTION_REQUIRED"); }
        var nm = c.getSystemService(NotificationManager.class);
        if (!nm.areNotificationsEnabled()) return;
        nm.createNotificationChannel(new NotificationChannel("sdk_settings", "应用通知设置", NotificationManager.IMPORTANCE_DEFAULT));
        PendingIntent open = PendingIntent.getActivity(c, app.hashCode(), settings,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        nm.notify("sdk_settings:" + app, 4, new Notification.Builder(c, "sdk_settings")
                .setSmallIcon(android.R.drawable.ic_menu_preferences).setContentTitle("应用通知设置")
                .setContentText("点按打开应用通知设置").setContentIntent(open).setAutoCancel(true).build());
    }
}
