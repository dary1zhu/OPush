package com.coloros.mcs;

import android.app.Instrumentation;
import android.app.Notification;
import android.app.NotificationManager;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.Bundle;

/** Synthetic icon policy checks; restores preferences and never enters the receipt/ACK path. */
final class NotificationGlyphDeviceChecks {
    static void run(Instrumentation test, Bundle out) throws Exception {
        var c = test.getTargetContext();
        var receipt = c.getSharedPreferences(CnNotificationReceipt.STATE, 0).getAll();
        var modeBefore = NotificationIconCatalog.mode(c);
        boolean colorBefore = NotificationIconCatalog.colorizeEnabled(c);
        NotificationIconCatalog.start(c);
        long until = android.os.SystemClock.elapsedRealtime() + 10000;
        while (NotificationIconCatalog.find("com.tencent.mobileqq") == null
                && android.os.SystemClock.elapsedRealtime() < until) Thread.sleep(100);
        var manager = c.getSystemService(NotificationManager.class);
        test.runOnMainSync(() -> {
            var ui = new ReleaseUi(c);
            var selected = new NotificationIconCatalog.Mode[]{NotificationIconCatalog.Mode.ORIGINAL};
            var selector = ui.iconModeSelector(selected[0], mode -> selected[0] = mode);
            if (selector.getChildCount() != 3) throw new AssertionError("ICON_SELECTOR_SEGMENTS");
            for (int n = 0; n < 3; n++) {
                var button = (android.widget.RadioButton) selector.getChildAt(n);
                button.performClick();
                if (!button.isChecked() || selected[0] != NotificationIconCatalog.Mode.values()[n])
                    throw new AssertionError("ICON_SELECTOR_CLICK");
            }
            var icon = ui.applicationIcon("com.wzn556.notifyme", "NotifyMe", 48);
            try {
                if (!NotificationGlyph.draw(icon.getDrawable()).sameAs(NotificationGlyph.draw(
                        c.getPackageManager().getApplicationIcon("com.wzn556.notifyme"))))
                    throw new AssertionError("APPLICATION_LIST_ICON");
            } catch (android.content.pm.PackageManager.NameNotFoundException missing) {
                throw new AssertionError(missing);
            }
            out.putBoolean("three_native_segments_clickable", true);
            out.putBoolean("application_list_uses_real_app_icon", true);
        });
        int cases = 0;
        try {
            for (String app : new String[]{"com.wzn556.notifyme", "com.tencent.mobileqq"}) {
                var catalog = NotificationIconCatalog.find(app);
                out.putBoolean(app + "_catalog_match", catalog != null);
                if (app.equals("com.tencent.mobileqq") && catalog == null)
                    throw new IllegalStateException("CATALOG_NOT_READY");
                for (int mode = 0; mode < 4; mode++) {
                    NotificationIconCatalog.setMode(c, mode == 0 ? NotificationIconCatalog.Mode.ORIGINAL
                            : mode == 1 ? NotificationIconCatalog.Mode.APPLICATION : NotificationIconCatalog.Mode.ANIP);
                    NotificationIconCatalog.setColorizeEnabled(c, mode == 3);
                    var expected = NotificationGlyph.resolve(c, app);
                    String tag = "opush:synthetic:icon-policy:v2:" + app;
                    int id = 1961930 + mode;
                    for (var n : manager.getActiveNotifications())
                        if (tag.equals(n.getTag()) && n.getId() == id)
                            throw new IllegalStateException("SYNTHETIC_SLOT_PRESENT");
                    NotificationPublisher.Result publication = null;
                    android.app.PendingIntent pending = null;
                    try (var message = new McsNotificationMessage()) {
                        message.appPackage = app;
                        message.title = "Icon policy check";
                        message.content = "Synthetic local notification";
                        pending = NotificationClickIntent.create(c, message, tag, id);
                        publication = CnNotificationReceipt.post(c, message, tag, id);
                        Notification notification = await(c, tag, id);
                        var small = NotificationGlyph.draw(notification.getSmallIcon().loadDrawable(c));
                        if (!visible(small)) throw new IllegalStateException("INVISIBLE_SMALL_ICON");
                        boolean replaced = expected.bitmap() != null;
                        if (replaced) {
                            if (!small.sameAs(NotificationGlyph.draw(new android.graphics.drawable.BitmapDrawable(
                                    c.getResources(), expected.bitmap()))))
                                throw new IllegalStateException("ADAPTED_ICON_MISMATCH");
                        } else {
                            if (!small.sameAs(NotificationGlyph.draw(NotificationGlyph.original(c, app).loadDrawable(c))))
                                throw new IllegalStateException("ORIGINAL_ICON_CHANGED");
                        }
                        if (notification.getLargeIcon() != null) throw new IllegalStateException("UNREQUESTED_LARGE_ICON");
                        int expectedColor = expected.color() == null ? 0 : expected.color();
                        if (notification.color != expectedColor) throw new IllegalStateException("ACCENT_MISMATCH");
                        out.putString(app + "_mode_" + mode, expected.source() + "/" + publication.mode());
                        cases++;
                    } finally {
                        if (publication != null) NotificationPublisher.cancel(c, publication.ownerPackage(), publication.mode(), tag, id);
                        if (pending != null) pending.cancel();
                    }
                }
            }
        } finally {
            NotificationIconCatalog.setMode(c, modeBefore);
            NotificationIconCatalog.setColorizeEnabled(c, colorBefore);
        }
        if (!receipt.equals(c.getSharedPreferences(CnNotificationReceipt.STATE, 0).getAll()))
            throw new IllegalStateException("RECEIPT_CHANGED");
        out.putInt("synthetic_icon_cases", cases);
        out.putBoolean("receipt_unchanged", true);
        out.putBoolean("icon_settings_restored", modeBefore == NotificationIconCatalog.mode(c)
                && colorBefore == NotificationIconCatalog.colorizeEnabled(c));
    }

    private static boolean visible(Bitmap bitmap) {
        for (int x = 0; x < bitmap.getWidth(); x++) for (int y = 0; y < bitmap.getHeight(); y++)
            if (Color.alpha(bitmap.getPixel(x, y)) > 32) return true;
        return false;
    }

    private static Notification await(android.content.Context c, String tag, int id) throws Exception {
        long until = android.os.SystemClock.elapsedRealtime() + 5000;
        while (android.os.SystemClock.elapsedRealtime() < until) {
            for (var item : c.getSystemService(NotificationManager.class).getActiveNotifications())
                if (tag.equals(item.getTag()) && item.getId() == id) return item.getNotification();
            Thread.sleep(50);
        }
        throw new IllegalStateException("SYNTHETIC_NOT_POSTED");
    }
}
