package com.coloros.mcs;

import android.app.NotificationManager;
import android.content.Context;
import android.os.Bundle;

/** Provider-owned synthetic messages only; no client/cloud/cursor state is changed. */
final class NotificationClassificationDeviceChecks {
    static void run(Context c, Bundle out) throws Exception {
        var nm = c.getSystemService(NotificationManager.class);
        var before = c.getSharedPreferences(CnNotificationReceipt.STATE, 0).getAll();
        var created = new java.util.ArrayList<String>();
        var pending = new java.util.ArrayList<android.app.PendingIntent>();
        var tags = new java.util.ArrayList<String>();
        var names = new java.util.HashSet<String>();
        try {
            for (var kind : new PushNotificationClassification[]{PushNotificationClassification.NORMAL,
                    PushNotificationClassification.MARKETING, PushNotificationClassification.IM}) {
                String id = kind.channelId(c.getPackageName()), tag = "classification-check-v1-" + kind.name();
                if (nm.getNotificationChannel(id) == null) created.add(id);
                tags.add(tag);
                try (var m = new McsNotificationMessage()) {
                    m.appPackage = c.getPackageName(); m.title = "Framework 分类合成验收";
                    m.content = "本地测试，不发送云端消息"; m.secondClassify = kind.name();
                    pending.add(NotificationClickIntent.create(c, m, tag));
                    CnNotificationReceipt.post(c, m, tag);
                    android.app.Notification notification = null;
                    long until = android.os.SystemClock.elapsedRealtime() + 3000;
                    while (notification == null && android.os.SystemClock.elapsedRealtime() < until) {
                        for (var item : nm.getActiveNotifications()) if (tag.equals(item.getTag())) notification = item.getNotification();
                        if (notification == null) Thread.sleep(25);
                    }
                    if (notification == null || !id.equals(notification.getChannelId()) || !"OPPO Push".equals(notification.category))
                        throw new IllegalStateException("NOTIFICATION_CATEGORY_OR_CHANNEL");
                    String label = nm.getNotificationChannel(id).getName().toString();
                    if (!kind.channelName.equals(label)) throw new IllegalStateException("CHANNEL_NAME");
                    names.add(label);
                    for (var notYetUsed : new PushNotificationClassification[]{PushNotificationClassification.ACCOUNT, PushNotificationClassification.ORDER}) {
                        if (nm.getNotificationChannel(notYetUsed.channelId(c.getPackageName())) != null)
                            throw new IllegalStateException("CHANNEL_CREATED_BEFORE_FIRST_NOTIFICATION");
                    }
                }
            }
            NotificationPublisher.renameOwnedPushChannels(c);
            if (names.size() != 3) throw new IllegalStateException("CHANNELS_MERGED");
            out.putBoolean("normal_marketing_im_channels_are_distinct", true);
            out.putBoolean("unused_classification_channels_not_created", true);
            out.putBoolean("notification_category_is_oppo_push", true);
            out.putString("normal_channel_name", nm.getNotificationChannel(PushNotificationClassification.NORMAL.channelId(c.getPackageName())).getName().toString());
            out.putString("marketing_channel_name", nm.getNotificationChannel(PushNotificationClassification.MARKETING.channelId(c.getPackageName())).getName().toString());
            if (!before.equals(c.getSharedPreferences(CnNotificationReceipt.STATE, 0).getAll())) throw new IllegalStateException("RECEIPT_CHANGED");
            out.putBoolean("receipt_unchanged_no_cloud_operation", true);
        } finally {
            for (String tag : tags) nm.cancel(tag, 2);
            for (var intent : pending) intent.cancel();
            for (String id : created) nm.deleteNotificationChannel(id);
        }
    }
}
