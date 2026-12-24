package com.coloros.mcs;

import static org.junit.Assert.*;

import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.ResolveInfo;
import android.content.pm.ServiceInfo;
import android.graphics.drawable.LayerDrawable;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.RadioButton;
import android.widget.TextView;
import java.time.Duration;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 32)
public class ReleaseMotionTest {
    @Test public void statusPageOmitsRemovedPingAndRuntimeSummary() {
        var controller = Robolectric.buildActivity(ReleaseActivity.class);
        var activity = controller.get();
        activity.getPreferences(0).edit().clear().commit();
        controller.create().start().resume().visible();
        try {
            var root = activity.getWindow().getDecorView();
            assertNull(text(root, "即时心跳"));
            assertNull(text(root, "当前运行摘要"));
            assertNull(text(root, "会话阶段"));
            assertNotNull(text(root, "重启服务"));
        } finally {
            controller.pause().stop().destroy();
        }
    }

    @Test public void statusRegionOpensAdvancedAndReturnsToOriginalScroll() {
        var controller = Robolectric.buildActivity(ReleaseActivity.class);
        var activity = controller.get();
        activity.getPreferences(0).edit().clear().putInt("release_console_tab", 0).commit();
        activity.getSharedPreferences("enrollment_state", 0).edit()
                .putString("region_selection", "CN").putString("service_region", "CN").commit();
        ReleaseSettingsLayoutTest.useFakeZygiskModule(activity, new ReleaseSettingsLayoutTest.FakeZygiskModule());
        controller.create().start().resume().visible();
        try {
            var root = activity.getWindow().getDecorView();
            var ui = new ReleaseUi(activity);
            int width = ui.dp(320), height = ui.dp(360);
            root.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
            root.layout(0, 0, width, height);
            var scroll = ReflectionHelpers.<android.widget.ScrollView>getField(activity, "scroll");
            scroll.scrollTo(0, ui.dp(45));
            int original = scroll.getScrollY();
            assertTrue(original > 0);
            var region = (View) text(root, "连接区域").getParent();
            assertTrue(region.isClickable());
            assertTrue(region.isFocusable());
            assertTrue(region.getContentDescription().toString().contains("打开高级设置"));
            View duration = (View) text(root, "长连接时长").getParent();
            assertFalse(duration.isClickable());
            region.performClick();
            ReleaseSettingsLayoutTest.settleMotion();
            assertEquals(3, (int) ReflectionHelpers.<Integer>getField(activity, "selectedTab"));
            var settings = ReflectionHelpers.<ReleaseSettings>getField(activity, "settings");
            assertEquals(ReleaseSettings.Page.ADVANCED, settings.page);
            assertNotNull(text(root, "推送区域"));
            assertFalse(ReflectionHelpers.<Boolean>getField(settings, "regionExpanded"));
            assertEquals(View.GONE, ReflectionHelpers.<View>getField(settings, "regionBody").getVisibility());
            assertEquals(ServiceRegion.Selection.CHINA, ServiceRegion.selection(activity));
            activity.onBackPressed();
            ReleaseSettingsLayoutTest.settleMotion();
            assertEquals(0, (int) ReflectionHelpers.<Integer>getField(activity, "selectedTab"));
            assertEquals(ReleaseSettings.Page.HOME, settings.page);
            root.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
            root.layout(0, 0, width, height);
            var restored = ReflectionHelpers.<android.widget.ScrollView>getField(activity, "scroll");
            ReflectionHelpers.callInstanceMethod(restored.getViewTreeObserver(), "dispatchOnPreDraw");
            assertEquals(original, restored.getScrollY());
            assertNotNull(text(root, "连接区域"));
            assertEquals(ServiceRegion.Selection.CHINA, ServiceRegion.selection(activity));
            // An ordinary settings entry still returns to the settings home, not status.
            ReleaseSettingsLayoutTest.open(root, "设置", "高级设置");
            ReleaseSettingsLayoutTest.settleMotion();
            activity.onBackPressed();
            ReleaseSettingsLayoutTest.settleMotion();
            assertEquals(3, (int) ReflectionHelpers.<Integer>getField(activity, "selectedTab"));
            assertEquals(ReleaseSettings.Page.HOME, settings.page);
        } finally {
            controller.pause().stop().destroy();
        }
    }

    @Test public void filterChangeKeepsHeaderAndListHostsInPlace() {
        var context = RuntimeEnvironment.getApplication();
        var manager = Shadows.shadowOf(context.getPackageManager());
        for (String app : new String[]{"synthetic.motion.tpns", "synthetic.motion.other"}) {
            var info = new PackageInfo();
            info.packageName = app;
            var service = new ServiceInfo();
            service.packageName = app;
            service.name = app.endsWith("tpns")
                    ? "com.tencent.android.tpush.service.XGPushService"
                    : "synthetic.motion.other.PushService";
            info.services = new ServiceInfo[]{service};
            manager.installPackage(info);
            var match = new ResolveInfo();
            match.serviceInfo = service;
            manager.addResolveInfoForIntent(new Intent(RegistrationCallbackFrame.ACTION), match);
        }
        var controller = Robolectric.buildActivity(ReleaseActivity.class);
        var activity = controller.get();
        activity.getPreferences(0).edit().clear()
                .putInt("release_console_tab", 1).commit();
        controller.create().start().resume().visible();
        try {
            var root = activity.getWindow().getDecorView();
            var header = (ViewGroup) ReflectionHelpers.getField(activity, "appsFilterHost");
            var list = (ViewGroup) ReflectionHelpers.getField(activity, "appsListHost");
            assertNotNull(header);
            assertNotNull(list);

            text(root, "TPNS 1").performClick();

            assertSame(header, ReflectionHelpers.getField(activity, "appsFilterHost"));
            assertSame(list, ReflectionHelpers.getField(activity, "appsListHost"));
            assertNotNull(text(root, "synthetic.motion.tpns"));
            assertNull(text(root, "synthetic.motion.other"));
        } finally {
            controller.pause().stop().destroy();
        }
    }

    @Test public void customDialogUsesReleaseWindowMotion() {
        var controller = Robolectric.buildActivity(ReleaseActivity.class);
        var activity = controller.get();
        activity.getPreferences(0).edit().clear()
                .putInt("release_console_tab", 3).commit();
        controller.create();
        try {
            var root = activity.getWindow().getDecorView();
            ReleaseSettingsLayoutTest.open(root, "通知图标", "图标库", "下载线路");
            var dialog = org.robolectric.shadows.ShadowDialog.getLatestDialog();
            assertNotNull(dialog);
            assertNotNull(dialog.getWindow());
            assertEquals(R.style.ReleaseDialogAnimation,
                    dialog.getWindow().getAttributes().windowAnimations);
        } finally {
            controller.destroy();
        }
    }

    @Test public void zygiskDialogUsesGentleTallMotionAndPreSizedWindow() throws Exception {
        var controller = Robolectric.buildActivity(ReleaseActivity.class);
        var activity = controller.get();
        activity.getPreferences(0).edit().clear()
                .putInt("release_console_tab", 3).commit();
        ReleaseSettingsLayoutTest.useFakeZygiskModule(activity, new ReleaseSettingsLayoutTest.FakeZygiskModule());
        controller.create().start().resume().visible();
        try {
            var root = activity.getWindow().getDecorView();
            ReleaseSettingsLayoutTest.open(root, "高级设置");
            ReleaseSettingsLayoutTest.settleMotion();
            ReleaseSettingsLayoutTest.awaitZygisk(activity);
            ReleaseSettingsLayoutTest.open(root, "Zygisk 目标应用");
            var dialog = org.robolectric.shadows.ShadowDialog.getLatestDialog();
            assertNotNull(dialog);
            var attributes = dialog.getWindow().getAttributes();
            assertEquals(R.style.ReleaseTallDialogAnimation, attributes.windowAnimations);
            assertEquals(Gravity.CENTER, attributes.gravity);
            int expected = Math.min(Math.round(560 * activity.getResources()
                    .getDisplayMetrics().density), activity.getResources()
                    .getDisplayMetrics().widthPixels - Math.round(32 * activity.getResources()
                    .getDisplayMetrics().density));
            assertEquals(expected, attributes.width);
        } finally {
            controller.pause().stop().destroy();
        }
    }

    @Test public void clientDetailsKeepsOutgoingPageUntilMotionEnds() throws Exception {
        var context = RuntimeEnvironment.getApplication();
        String app = "synthetic.motion.client";
        var info = new PackageInfo();
        info.packageName = app;
        info.applicationInfo = new ApplicationInfo();
        info.applicationInfo.packageName = app;
        info.applicationInfo.nonLocalizedLabel = "动效应用";
        Shadows.shadowOf(context.getPackageManager()).installPackage(info);
        ClientRegistrationStore.state(context, app, "").edit()
                .putString("client_package", app)
                .putString("result", "APP_REGISTRATION_ACCEPTED")
                .putString("registration_id", "motion-registration")
                .putString("signer", "synthetic").commit();
        var match = new ResolveInfo();
        match.serviceInfo = new ServiceInfo();
        match.serviceInfo.packageName = app;
        match.serviceInfo.name = app + ".PushService";
        Shadows.shadowOf(context.getPackageManager()).addResolveInfoForIntent(
                new Intent(RegistrationCallbackFrame.ACTION), match);

        var controller = Robolectric.buildActivity(ReleaseActivity.class);
        var activity = controller.get();
        activity.getPreferences(0).edit().clear()
                .putInt("release_console_tab", 1).commit();
        controller.create().start().resume().visible();
        try {
            var root = activity.getWindow().getDecorView();
            root.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY));
            root.layout(0, 0, 1080, 1920);
            description(root, "动效应用，查看应用详情").performClick();
            assertTrue(ReflectionHelpers.getField(activity, "outgoingPage") instanceof android.widget.ScrollView);
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(
                    Duration.ofMillis(ReleaseUi.MOTION_PAGE_MS + 120L));
            assertNull(ReflectionHelpers.getField(activity, "outgoingPage"));
        } finally {
            controller.pause().stop().destroy();
        }
    }

    @Test public void openingSettingsDuringLogTransitionStartsSubpageMotion() {
        var controller = Robolectric.buildActivity(ReleaseActivity.class);
        var activity = controller.get();
        activity.getPreferences(0).edit().clear().putInt("release_console_tab", 2).commit();
        controller.create().start().resume().visible();
        try {
            var root = activity.getWindow().getDecorView();
            ReleaseSettingsLayoutTest.open(root, "设置");
            root.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY));
            root.layout(0, 0, 1080, 1920);
            View settings = ReflectionHelpers.getField(activity, "scroll");
            View titleBar = ReflectionHelpers.getField(activity, "header");
            assertEquals(settings.getAlpha(), titleBar.getAlpha(), .01f);
            assertEquals(settings.getTranslationX(), titleBar.getTranslationX(), .5f);
            assertNotNull(ReflectionHelpers.getField(activity, "outgoingPage"));
            ReleaseSettingsLayoutTest.open(root, "通知图标");
            assertSame(settings, ReflectionHelpers.getField(activity, "outgoingPage"));
            ReleaseSettingsLayoutTest.settleMotion();
            assertNull(ReflectionHelpers.getField(activity, "outgoingPage"));
            View incoming = ReflectionHelpers.getField(activity, "scroll");
            assertEquals(1f, incoming.getAlpha(), 0f);
            assertEquals(0f, incoming.getTranslationX(), 0f);
        } finally {
            controller.pause().stop().destroy();
        }
    }

    @Test public void advancedNavigationTapSurvivesRefreshBetweenDownAndUp() {
        var controller = Robolectric.buildActivity(ReleaseActivity.class);
        var activity = controller.get();
        activity.getPreferences(0).edit().clear().putInt("release_console_tab", 3).commit();
        ReleaseSettingsLayoutTest.useFakeZygiskModule(activity, new ReleaseSettingsLayoutTest.FakeZygiskModule());
        controller.create().start().resume().visible();
        try {
            ReleaseSettingsLayoutTest.settleMotion();
            layoutNavigation(activity);
            var root = activity.getWindow().getDecorView();
            var target = ReleaseSettingsLayoutTest.clickableRow(root, "高级设置");
            assertTrue(target.isShown());
            assertTrue(target.getWidth() > 0 && target.getHeight() > 0);
            var visible = new android.graphics.Rect();
            assertTrue(target.getGlobalVisibleRect(visible));
            int[] decorLocation = new int[2];
            root.getLocationOnScreen(decorLocation);
            int[] point = {visible.centerX() - decorLocation[0], visible.centerY() - decorLocation[1]};
            var received = new java.util.ArrayList<Integer>();
            target.setOnTouchListener((view, event) -> {
                received.add(event.getActionMasked());
                return false;
            });
            long downTime = android.os.SystemClock.uptimeMillis();
            assertTrue(dispatchTap(activity, android.view.MotionEvent.ACTION_DOWN, downTime, point));
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(110));
            assertTrue("Advanced row must receive DOWN before refresh: " + visible + " decor "
                    + java.util.Arrays.toString(decorLocation) + " touch " + java.util.Arrays.toString(point)
                    + " events " + received, received.contains(android.view.MotionEvent.ACTION_DOWN));
            // A changed visible home setting forces a real rebuild if touch protection is absent.
            var service = activity.getSharedPreferences(ReleaseServiceController.STATE, 0);
            service.edit().putBoolean("enabled", !service.getBoolean("enabled", true)).commit();
            ReflectionHelpers.callInstanceMethod(activity, "render");
            assertSame(target, ReleaseSettingsLayoutTest.clickableRow(root, "高级设置"));
            assertFalse(received.contains(android.view.MotionEvent.ACTION_CANCEL));
            layoutNavigation(activity);
            dispatchTap(activity, android.view.MotionEvent.ACTION_UP, downTime, point);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            var settings = ReflectionHelpers.<ReleaseSettings>getField(activity, "settings");
            assertEquals("Refresh must not swallow an in-progress actual tap",
                    ReleaseSettings.Page.ADVANCED, settings.page);
        } finally {
            controller.pause().stop().destroy();
        }
    }

    @Test public void repeatedAdvancedEntryKeepsCurrentPageAndClickTargetThroughRefresh() {
        var controller = Robolectric.buildActivity(ReleaseActivity.class);
        var activity = controller.get();
        activity.getPreferences(0).edit().clear().putInt("release_console_tab", 3).commit();
        ReleaseSettingsLayoutTest.useFakeZygiskModule(activity, new ReleaseSettingsLayoutTest.FakeZygiskModule());
        controller.create().start().resume().visible();
        try {
            var main = Shadows.shadowOf(Looper.getMainLooper());
            var root = activity.getWindow().getDecorView();
            var settings = ReflectionHelpers.<ReleaseSettings>getField(activity, "settings");
            ReleaseSettingsLayoutTest.settleMotion();
            for (int i = 0; i < 36; i++) {
                // Every fourth cycle re-enters during the previous return motion.
                if (i > 0 && i % 4 == 0) main.idleFor(Duration.ofMillis(310));
                else ReleaseSettingsLayoutTest.settleMotion();
                layoutNavigation(activity);
                assertEquals("home " + i, ReleaseSettings.Page.HOME, settings.page);
                var row = ReleaseSettingsLayoutTest.clickableRow(root, "高级设置");
                ReflectionHelpers.callInstanceMethod(activity, "render");
                assertSame("unchanged home must not recreate live row", row,
                        ReleaseSettingsLayoutTest.clickableRow(root, "高级设置"));
                layoutNavigation(activity);
                tapWithRefresh(activity, row, i % 3 == 0 ? 30 : 0);
                assertEquals("entry " + i, ReleaseSettings.Page.ADVANCED, settings.page);
                if (i % 4 == 1) {
                    // Immediate system Back even if entry animation hasn't settled.
                    activity.onBackPressed();
                } else {
                    ReleaseSettingsLayoutTest.settleMotion();
                    layoutNavigation(activity);
                    var region = ReleaseSettingsLayoutTest.clickableRow(root, "推送区域");
                    var targets = ReleaseSettingsLayoutTest.clickableRow(root, "Zygisk 目标应用");
                    ReflectionHelpers.callInstanceMethod(activity, "render");
                    assertSame(region, ReleaseSettingsLayoutTest.clickableRow(root, "推送区域"));
                    // Model callback may legitimately change the target row once.
                    if (targets.isEnabled()) assertSame(targets,
                            ReleaseSettingsLayoutTest.clickableRow(root, "Zygisk 目标应用"));
                    var back = ReflectionHelpers.<View>getField(activity, "settingsBack");
                    tapWithRefresh(activity, back, 10);
                }
                assertEquals("return " + i, ReleaseSettings.Page.HOME, settings.page);
            }
            ReleaseSettingsLayoutTest.settleMotion();
            assertQuiescentNavigation(activity);
            // Navigate another settings page, then return and enter Advanced again.
            ReleaseSettingsLayoutTest.open(root, "通知图标");
            ReleaseSettingsLayoutTest.settleMotion();
            activity.onBackPressed();
            ReleaseSettingsLayoutTest.settleMotion();
            layoutNavigation(activity);
            tapWithRefresh(activity, ReleaseSettingsLayoutTest.clickableRow(root, "高级设置"), 20);
            assertEquals(ReleaseSettings.Page.ADVANCED, settings.page);
            activity.onBackPressed();
            ReleaseSettingsLayoutTest.settleMotion();
            assertQuiescentNavigation(activity);
        } finally {
            controller.pause().stop().destroy();
        }
    }

    @Test public void statusShortcutAndAdvancedControlsSurviveTouchAndCancelledGesture() throws Exception {
        var controller = Robolectric.buildActivity(ReleaseActivity.class);
        var activity = controller.get();
        activity.getPreferences(0).edit().clear().putInt("release_console_tab", 0).commit();
        ReleaseSettingsLayoutTest.useFakeZygiskModule(activity, new ReleaseSettingsLayoutTest.FakeZygiskModule());
        controller.create().start().resume().visible();
        try {
            var root = activity.getWindow().getDecorView();
            var settings = ReflectionHelpers.<ReleaseSettings>getField(activity, "settings");
            for (int i = 0; i < 12; i++) {
                ReleaseSettingsLayoutTest.settleMotion();
                layoutRealWindow(activity);
                View metric = (View) text(root, "连接区域").getParent();
                tapWithRefresh(activity, metric, 15);
                assertEquals(ReleaseSettings.Page.ADVANCED, settings.page);
                ReleaseSettingsLayoutTest.settleMotion();
                ReleaseSettingsLayoutTest.awaitZygisk(activity);
                ReflectionHelpers.callInstanceMethod(activity, "render");
                layoutRealWindow(activity);
                if (i == 0) {
                    // Force changed remainder data during a legitimate clickable model row.
                    var model = ReleaseSettingsLayoutTest.clickableRow(root, "伪装机型");
                    assertTrue(model.isEnabled());
                    int[] point = visibleCenter(activity, model);
                    long time = android.os.SystemClock.uptimeMillis();
                    assertTrue(dispatchTap(activity, android.view.MotionEvent.ACTION_DOWN, time, point));
                    activity.getSharedPreferences("zygisk_targets", 0).edit()
                            .putString("value", "synthetic.changed\n").commit();
                    ReflectionHelpers.callInstanceMethod(activity, "render");
                    assertSame(model, ReleaseSettingsLayoutTest.clickableRow(root, "伪装机型"));
                    dispatchTap(activity, android.view.MotionEvent.ACTION_UP, time, point);
                    Shadows.shadowOf(Looper.getMainLooper()).idle();
                    var dialog = org.robolectric.shadows.ShadowDialog.getLatestDialog();
                    assertTrue(dialog.isShowing());
                    dialog.dismiss(); // Never choose or write a profile.
                    ReleaseSettingsLayoutTest.settleMotion();
                    layoutRealWindow(activity);
                    var region = ReleaseSettingsLayoutTest.clickableRow(root, "推送区域");
                    point = visibleCenter(activity, region);
                    time = android.os.SystemClock.uptimeMillis();
                    dispatchTap(activity, android.view.MotionEvent.ACTION_DOWN, time, point);
                    ReflectionHelpers.callInstanceMethod(activity, "render");
                    dispatchTap(activity, android.view.MotionEvent.ACTION_CANCEL, time, point);
                    Shadows.shadowOf(Looper.getMainLooper()).idle();
                    assertFalse(ReflectionHelpers.<Boolean>getField(activity, "settingsTouchActive"));
                    assertFalse(ReflectionHelpers.<Boolean>getField(activity, "refreshDeferredByTouch"));
                    assertFalse(ReflectionHelpers.<Boolean>getField(settings, "regionExpanded"));
                    tapWithRefresh(activity, region, 12);
                    assertTrue(ReflectionHelpers.<Boolean>getField(settings, "regionExpanded"));
                }
                activity.onBackPressed();
                ReleaseSettingsLayoutTest.settleMotion();
                assertEquals(0, (int) ReflectionHelpers.<Integer>getField(activity, "selectedTab"));
                assertEquals(ReleaseSettings.Page.HOME, settings.page);
                assertQuiescentNavigation(activity);
            }
        } finally {
            controller.pause().stop().destroy();
        }
    }

    private static void assertQuiescentNavigation(ReleaseActivity activity) {
        assertNull(ReflectionHelpers.getField(activity, "outgoingPage"));
        assertNull(ReflectionHelpers.getField(activity, "outgoingHeader"));
        assertNull(ReflectionHelpers.getField(activity, "outgoingOverlay"));
        View scroll = ReflectionHelpers.getField(activity, "scroll");
        assertSame(ReflectionHelpers.getField(activity, "body"), scroll.getParent());
        assertEquals(0f, scroll.getTranslationX(), .01f);
        assertEquals(1f, scroll.getAlpha(), .01f);
        assertFalse(ReflectionHelpers.<Boolean>getField(activity, "settingsTouchActive"));
    }

    private static int[] visibleCenter(ReleaseActivity activity, View view) {
        var visible = new android.graphics.Rect();
        if (!view.getGlobalVisibleRect(visible)) {
            var scroll = ReflectionHelpers.<android.widget.ScrollView>getField(activity, "scroll");
            int[] target = new int[2], viewport = new int[2];
            view.getLocationInWindow(target);
            scroll.getLocationInWindow(viewport);
            scroll.scrollBy(0, target[1] - viewport[1] - new ReleaseUi(activity).dp(24));
            View root = activity.getWindow().getDecorView();
            int width = root.getWidth(), height = root.getHeight();
            root.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
            root.layout(0, 0, width, height);
        }
        var diagnosticScroll = ReflectionHelpers.<android.widget.ScrollView>getField(activity, "scroll");
        int[] location = new int[2], scrollLocation = new int[2];
        view.getLocationInWindow(location);
        diagnosticScroll.getLocationInWindow(scrollLocation);
        assertTrue("Expected actual visible target: " + view.getContentDescription() + " loc="
                + java.util.Arrays.toString(location) + " size=" + view.getWidth() + "x" + view.getHeight()
                + " scrollLoc=" + java.util.Arrays.toString(scrollLocation) + " scrollSize="
                + diagnosticScroll.getWidth() + "x" + diagnosticScroll.getHeight()
                + " scrollY=" + diagnosticScroll.getScrollY() + " contentHeight="
                + diagnosticScroll.getChildAt(0).getHeight() + " attached=" + view.isAttachedToWindow(),
                view.getGlobalVisibleRect(visible));
        int[] decor = new int[2];
        activity.getWindow().getDecorView().getLocationOnScreen(decor);
        return new int[]{visible.centerX() - decor[0], visible.centerY() - decor[1]};
    }

    private static void tapWithRefresh(ReleaseActivity activity, View target, int delayMs) {
        var point = visibleCenter(activity, target);
        long time = android.os.SystemClock.uptimeMillis();
        assertTrue(dispatchTap(activity, android.view.MotionEvent.ACTION_DOWN, time, point));
        if (delayMs > 0) Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(delayMs));
        ReflectionHelpers.callInstanceMethod(activity, "render");
        dispatchTap(activity, android.view.MotionEvent.ACTION_UP, time, point);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    private static void layoutRealWindow(ReleaseActivity activity) {
        // Use actual simulated display bounds rather than an artificially tall scroll
        // viewport that lies outside its Window's global visible area.
        View root = activity.getWindow().getDecorView();
        var metrics = activity.getResources().getDisplayMetrics();
        int width = metrics.widthPixels, height = metrics.heightPixels;
        root.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, width, height);
    }

    private static void layoutNavigation(ReleaseActivity activity) {
        View root = activity.getWindow().getDecorView();
        root.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, 1080, 1920);
    }

    private static boolean dispatchTap(ReleaseActivity activity, int action, long downTime, int[] point) {
        var event = android.view.MotionEvent.obtain(downTime, android.os.SystemClock.uptimeMillis(),
                action, point[0], point[1], 0);
        try { return activity.dispatchTouchEvent(event); }
        finally { event.recycle(); }
    }

    @Test public void settingsSubpageKeepsFirstLayoutThroughTransition() {
        var controller = Robolectric.buildActivity(ReleaseActivity.class);
        var activity = controller.get();
        activity.getPreferences(0).edit().clear()
                .putInt("release_console_tab", 3).commit();
        controller.create().start().resume().visible();
        try {
            var root = activity.getWindow().getDecorView();
            root.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY));
            root.layout(0, 0, 1080, 1920);
            ReleaseSettingsLayoutTest.open(root, "通知图标");
            assertNotNull(ReflectionHelpers.getField(activity, "outgoingPage"));
            View body = ReflectionHelpers.getField(activity, "body");
            View header = ReflectionHelpers.getField(activity, "header");
            View page = ReflectionHelpers.getField(activity, "scroll");
            assertNotNull(ReflectionHelpers.getField(activity, "outgoingHeader"));
            assertEquals(1080f, header.getTranslationX(), .5f);
            assertEquals(header.getTranslationX(), page.getTranslationX(), .5f);
            View connection = ReflectionHelpers.getField(activity, "connectionLine");
            assertEquals(View.GONE, connection.getVisibility());
            root.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY));
            root.layout(0, 0, 1080, 1920);
            int firstTop = body.getTop();
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(
                    Duration.ofMillis(ReleaseUi.MOTION_PAGE_MS + 120L));
            assertNull(ReflectionHelpers.getField(activity, "outgoingPage"));
            assertEquals(firstTop, body.getTop());
            assertNull(ReflectionHelpers.getField(activity, "outgoingHeader"));
            assertEquals(0f, header.getTranslationX(), .5f);
            assertEquals(0f, page.getTranslationX(), .5f);
        } finally {
            controller.pause().stop().destroy();
        }
    }

    @Test public void settingsWallpaperKeepsItsCropAcrossHeaderChanges() {
        var controller = Robolectric.buildActivity(ReleaseActivity.class);
        var activity = controller.get();
        activity.getPreferences(0).edit().putInt("release_console_tab", 3).commit();
        controller.create().start().resume().visible();
        try {
            ReleaseWallpaperController wallpaper = ReflectionHelpers.getField(activity, "wallpaper");
            var bitmap = android.graphics.Bitmap.createBitmap(160, 90,
                    android.graphics.Bitmap.Config.ARGB_8888);
            ReflectionHelpers.callInstanceMethod(wallpaper, "update",
                    ReflectionHelpers.ClassParameter.from(android.graphics.Bitmap.class, bitmap));
            ViewGroup layer = ReflectionHelpers.getField(wallpaper, "layer");
            View header = ReflectionHelpers.getField(activity, "header");
            assertNull(header.getBackground());
            var image = (android.widget.ImageView) layer.getChildAt(0);
            var decor = activity.getWindow().getDecorView();
            int width = View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY);
            int height = View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY);
            decor.measure(width, height);
            decor.layout(0, 0, 1080, 1920);
            var crop = new android.graphics.Matrix(image.getImageMatrix());
            int[] before = new int[2];
            image.getLocationInWindow(before);
            assertTrue(image.getHeight() > 0);
            ReleaseSettingsLayoutTest.open(decor, "通知图标");
            decor.measure(width, height);
            decor.layout(0, 0, 1080, 1920);
            int[] after = new int[2];
            image.getLocationInWindow(after);
            assertArrayEquals(before, after);
            View subpageHeader = ReflectionHelpers.getField(activity, "header");
            assertNull(subpageHeader.getBackground());
            assertEquals(crop, image.getImageMatrix());
        } finally {
            controller.pause().stop().destroy();
        }
    }

    @Test public void returningDuringSettingsTransitionRestoresNavigationChrome() {
        var controller = Robolectric.buildActivity(ReleaseActivity.class);
        var activity = controller.get();
        activity.getPreferences(0).edit().clear()
                .putInt("release_console_tab", 3).commit();
        controller.create().start().resume().visible();
        try {
            var root = activity.getWindow().getDecorView();
            root.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY));
            root.layout(0, 0, 1080, 1920);
            ReleaseSettingsLayoutTest.open(root, "通知图标");
            activity.onBackPressed();
            ReleaseSettingsLayoutTest.settleMotion();

            var navigation = (View) ReflectionHelpers.getField(activity, "navigationContainer");
            var back = (View) ReflectionHelpers.getField(activity, "settingsBack");
            assertEquals(View.VISIBLE, navigation.getVisibility());
            assertEquals(1f, navigation.getAlpha(), .01f);
            assertEquals(0f, navigation.getTranslationY(), .5f);
            assertEquals(View.GONE, back.getVisibility());
            assertEquals(1f, back.getAlpha(), .01f);
            assertEquals(0f, back.getTranslationY(), .5f);
        } finally {
            controller.pause().stop().destroy();
        }
    }

    @Test public void iconModeSelectionAnimatesWithoutRebuildingSettings() {
        var controller = Robolectric.buildActivity(ReleaseActivity.class);
        var activity = controller.get();
        activity.getPreferences(0).edit().clear()
                .putInt("release_console_tab", 3).commit();
        controller.create().start().resume().visible();
        try {
            var root = activity.getWindow().getDecorView();
            ReleaseSettingsLayoutTest.open(root, "通知图标");
            root.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY));
            root.layout(0, 0, 1080, 1920);
            var anip = (RadioButton) text(root, "ANIP 适配图标");
            assertNotNull(anip);
            var group = (ViewGroup) anip.getParent();
            int before = anip.getCurrentTextColor();
            var pill = (ReleaseUi.SegmentPillDrawable)
                    ((LayerDrawable) group.getBackground()).getDrawable(1);
            float beforeLeft = pill.left();
            assertTrue(beforeLeft > 0);

            anip.performClick();

            assertEquals(NotificationIconCatalog.Mode.ANIP,
                    NotificationIconCatalog.mode(activity));
            assertSame(group, text(root, "ANIP 适配图标").getParent());
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(
                    Duration.ofMillis(ReleaseUi.SEGMENT_DURATION_MS + 100L));
            assertSame(group, text(root, "ANIP 适配图标").getParent());
            assertNotEquals(before, anip.getCurrentTextColor());
            assertEquals(group.getChildAt(2).getLeft(), pill.left(), .5f);
            assertTrue(pill.left() > beforeLeft);
        } finally {
            controller.pause().stop().destroy();
        }
    }

    @Test public void statusTextUpdatesInPlaceAcrossRefreshes() {
        var context = RuntimeEnvironment.getApplication();
        context.getSharedPreferences(CnSessionService.STATE, 0).edit()
                .putString("phase", "CONNECTING").commit();
        var controller = Robolectric.buildActivity(ReleaseActivity.class);
        var activity = controller.get();
        activity.getPreferences(0).edit().clear()
                .putInt("release_console_tab", 0).commit();
        controller.create().start().resume().visible();
        try {
            var root = activity.getWindow().getDecorView();
            var headline = (TextView) ReflectionHelpers.getField(activity, "statusHeadline");
            var description = (org.tiqian.android.view.CjkTextView) ReflectionHelpers.getField(activity, "statusDescription");
            assertNotNull(headline);
            assertNotNull(description);
            assertEquals("正在建立连接", headline.getText().toString());

            context.getSharedPreferences(CnSessionService.STATE, 0).edit()
                    .putString("phase", "BACKOFF")
                    .putInt("consecutive_failures", 2)
                    .putLong("retry_delay_ms", 5000).commit();
            ReflectionHelpers.callInstanceMethod(activity, "render");
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(
                    ReleaseUi.MOTION_TEXT_OUT_MS + ReleaseUi.MOTION_TEXT_IN_MS + 120L));

            assertSame(headline, ReflectionHelpers.getField(activity, "statusHeadline"));
            assertSame(description, ReflectionHelpers.getField(activity, "statusDescription"));
            assertEquals("连接中断，正在重试", headline.getText().toString());
            assertTrue(root.isAttachedToWindow());
        } finally {
            controller.pause().stop().destroy();
        }
    }

    private static View text(View view, String value) {
        if (view instanceof TextView text && value.contentEquals(text.getText())) return view;
        if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                var match = text(group.getChildAt(i), value);
                if (match != null) return match;
            }
        }
        return null;
    }

    private static View description(View view, String value) {
        if (value.contentEquals(view.getContentDescription() == null
                ? "" : view.getContentDescription())) return view;
        if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                var match = description(group.getChildAt(i), value);
                if (match != null) return match;
            }
        }
        return null;
    }
}
