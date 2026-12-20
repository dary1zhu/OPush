package com.coloros.mcs;

import android.app.Instrumentation;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import java.nio.charset.StandardCharsets;

/** Posts only a local synthetic notification. A real SystemUI tap must open the unchanged Demo detail page. */
final class NotificationClickDeviceChecks {
    static void run(Instrumentation test, int type, Bundle result) throws Exception {
        run(test, type, false, result);
    }
    static void run(Instrumentation test, int type, boolean relay, Bundle result) throws Exception {
        if (type != 1 && type != 4 && type != 5) throw new IllegalArgumentException("CLICK_TEST_TYPE");
        var c = test.getTargetContext();
        var automation = test.getUiAutomation();
        var serviceInfo = automation.getServiceInfo();
        serviceInfo.flags |= android.accessibilityservice.AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS
                | android.accessibilityservice.AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS;
        automation.setServiceInfo(serviceInfo);
        String app = "com.heytap.push.demo", tag = "notification-click-check-v1-" + type;
        String activity = ".component.activity.InternalActivity" + (type == 5 ? "1" : "");
        result.putInt("click_type", type);
        result.putBoolean("relay", relay);
        result.putString("click_stage", "DEMO_START");
        shell(test, "am start --activity-clear-top -n com.heytap.push.demo/.component.DemoActivity");
        long mainUntil = android.os.SystemClock.elapsedRealtime() + 5000;
        while (!atActivity(test, app, ".component.DemoActivity")) {
            if (android.os.SystemClock.elapsedRealtime() >= mainUntil) throw new IllegalStateException("DEMO_START_TIMEOUT");
            Thread.sleep(100);
        }
        var before = c.getSharedPreferences(CnNotificationReceipt.STATE, 0).getAll();
        try (var m = new McsNotificationMessage()) {
            m.appPackage = app; m.title = "Framework 点击验收 " + type;
            m.content = "合成普通通知：点击应打开 Demo 详情页，不发送云端消息";
            m.clickActionType = type;
            m.clickActionActivity = type == 1 ? "com.suning.mobile.psc.yunxin.oppo.push" : app + activity;
            m.clickActionUrl = "wangyy://com.wangyy.sample:8888/goodsDetail";
            m.actionParameters = "{\"framework_click_test\":\"synthetic-" + type + "\",\"page\":\"详情 & +\"}";
            var intended = NotificationClickIntent.resolve(c, m);
            if (intended.getComponent() == null || !(app + activity).equals(intended.getComponent().getClassName()))
                throw new IllegalStateException("DETAIL_ROUTE");
            var publication = CnNotificationReceipt.post(c, m, tag, m.notificationId(2),
                    new NotificationImage.Result(null, "absent"),
                    new NotificationImage.Result(null, "absent"),
                    new NotificationClickContext(0, "synthetic"), relay);
            try {
                result.putString("publication_mode", publication.mode());
                result.putString("click_stage", "SEARCH_SYNTHETIC_NOTIFICATION");
                Bundle ready = new Bundle(); ready.putBoolean("synthetic_notification_ready", true);
                ready.putInt("click_type", type); test.sendStatus(0, ready);
                shell(test, "cmd statusbar expand-notifications");
                long tapUntil = android.os.SystemClock.elapsedRealtime() + 10000;
                boolean tapped = false;
                int candidates = 0;
                boolean scrolled = false;
                boolean expanded = false;
                long lastExpand = 0;
                String label = c.getPackageManager().getApplicationLabel(c.getPackageManager().getApplicationInfo(app, 0)).toString();
                var ids = new java.util.TreeSet<String>();
                while (!tapped && android.os.SystemClock.elapsedRealtime() < tapUntil) {
                    var root = test.getUiAutomation().getRootInActiveWindow();
                    result.putString("active_window", root == null ? "none" : "com.android.systemui".contentEquals(root.getPackageName()) ? "systemui" : "other");
                    if ((root == null || !"com.android.systemui".contentEquals(root.getPackageName()))
                            && android.os.SystemClock.elapsedRealtime() - lastExpand > 1000) {
                        shell(test, "cmd statusbar expand-notifications");
                        lastExpand = android.os.SystemClock.elapsedRealtime();
                    }
                    if (root != null && "com.android.systemui".contentEquals(root.getPackageName())) {
                        for (var node : textNodes(root, m.title)) {
                            candidates++;
                            if (!(String.valueOf(node.getText()).contains(m.title)
                                    || String.valueOf(node.getContentDescription()).contains(m.title))) continue;
                            while (node != null && !node.isClickable()) node = node.getParent();
                            if (node != null) tapped = node.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK);
                            if (tapped) break;
                        }
                        if (!tapped) {
                            expanded |= expandTarget(root, label);
                            scrolled |= scroll(root, ids);
                        }
                    }
                    if (!tapped) Thread.sleep(250);
                }
                result.putInt("synthetic_candidates", candidates);
                result.putBoolean("notification_shade_scrolled", scrolled);
                result.putBoolean("target_notification_group_expanded", expanded);
                if (!tapped) result.putString("systemui_resource_ids", String.join(",", ids));
                result.putBoolean("systemui_tap_performed", tapped);
                if (!tapped) throw new IllegalStateException("SYNTHETIC_NOTIFICATION_NOT_VISIBLE");
                result.putString("click_stage", "VERIFY_DETAIL");
                long until = android.os.SystemClock.elapsedRealtime() + 60000;
                while (!atActivity(test, app, activity)) {
                    if (android.os.SystemClock.elapsedRealtime() >= until) throw new IllegalStateException("SYSTEMUI_CLICK_TIMEOUT");
                    Thread.sleep(250);
                }
                if (!before.equals(c.getSharedPreferences(CnNotificationReceipt.STATE, 0).getAll()))
                    throw new IllegalStateException("RECEIPT_STATE_CHANGED");
                result.putInt("click_type", type);
                result.putBoolean("synthetic_notification_tapped_by_systemui", true);
                result.putBoolean("systemui_click_opened_unchanged_demo_detail", true);
                result.putBoolean("receipt_cursor_unchanged", true);
                result.putBoolean("no_cloud_registration_or_test_send", true);
                result.putString("click_stage", "COMPLETE");
            } finally {
                NotificationPublisher.cancel(c, publication.ownerPackage(), publication.mode(), tag, 2);
                NotificationClickIntent.create(c, m, tag, 2,
                        new NotificationClickContext(0, "synthetic"), relay).cancel();
            }
        }
    }
    private static java.util.List<android.view.accessibility.AccessibilityNodeInfo> textNodes(
            android.view.accessibility.AccessibilityNodeInfo root, String text) {
        var found = new java.util.ArrayList<android.view.accessibility.AccessibilityNodeInfo>();
        var pending = new java.util.ArrayDeque<android.view.accessibility.AccessibilityNodeInfo>(); pending.add(root);
        int visited = 0;
        while (!pending.isEmpty() && visited++ < 4096) {
            var node = pending.removeFirst();
            if (String.valueOf(node.getText()).contains(text)) found.add(node);
            for (int i = 0; i < node.getChildCount(); i++) { var child = node.getChild(i); if (child != null) pending.add(child); }
        }
        return found;
    }
    private static boolean expandTarget(android.view.accessibility.AccessibilityNodeInfo root, String label) {
        for (var node : textNodes(root, label)) {
            while (node != null && !"com.android.systemui:id/expandableNotificationRow".equals(node.getViewIdResourceName())) node = node.getParent();
            if (node == null) continue;
            if (node.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_EXPAND)) return true;
            for (var button : node.findAccessibilityNodeInfosByViewId("android:id/expand_button_touch_container")) {
                String description = String.valueOf(button.getContentDescription()).toLowerCase(java.util.Locale.ROOT);
                if ((description.contains("展开") || description.startsWith("expand")) && button.isClickable()
                        && button.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)) return true;
            }
        }
        return false;
    }
    private static boolean scroll(android.view.accessibility.AccessibilityNodeInfo root, java.util.Set<String> ids) {
        var pending = new java.util.ArrayDeque<android.view.accessibility.AccessibilityNodeInfo>(); pending.add(root);
        android.view.accessibility.AccessibilityNodeInfo scroll = null;
        int visited = 0;
        while (!pending.isEmpty() && visited++ < 512) {
            var node = pending.removeFirst(); String id = node.getViewIdResourceName();
            if (id != null && (id.startsWith("com.android.systemui:id/") || id.startsWith("android:id/")) && ids.size() < 96) ids.add(id);
            if ("com.android.systemui:id/notification_stack_scroller".equals(id)) scroll = node;
            for (int i = 0; i < node.getChildCount(); i++) { var child = node.getChild(i); if (child != null) pending.add(child); }
        }
        return scroll != null && scroll.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_FORWARD);
    }
    private static boolean atActivity(Instrumentation test, String app, String activity) throws Exception {
        return shell(test, "dumpsys window").lines()
                .filter(line -> line.contains("mCurrentFocus="))
                .findFirst().map(line -> line.contains(app + "/" + activity + "}") || line.contains(app + "/" + app + activity + "}"))
                .orElse(false);
    }
    private static String shell(Instrumentation test, String command) throws Exception {
        try (var fd = test.getUiAutomation().executeShellCommand(command);
             var input = new ParcelFileDescriptor.AutoCloseInputStream(fd)) {
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
