package com.coloros.mcs;

import static org.junit.Assert.*;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.Intent;
import android.os.Looper;
import android.text.Selection;
import android.text.Spannable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import java.time.Duration;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 32)
public class ReleaseClientDetailsTest {
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    @Test public void settingsParagraphWrapsWithoutTakingOverRowClicks() {
        var ui = new ReleaseUi(RuntimeEnvironment.getApplication());
        String value = "仅对已登记客户端生效；普通安装不要求 Root 或 LSPosed。";
        var row = ui.settingRow("高级运行", value, null, false);
        var body = (org.tiqian.android.view.CjkTextView) text(row, value);
        assertNotNull(body);
        assertEquals(3, body.getMaxLines());
        assertEquals(ui.MUTED, body.getContent().getTextColor());
        assertFalse(body.isClickable());
        assertFalse(body.isFocusable());
        body.measure(View.MeasureSpec.makeMeasureSpec(ui.dp(140), View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int wrapped = body.getMeasuredHeight();
        TiqianTextKt.updateBody(body, "已连接");
        body.measure(View.MeasureSpec.makeMeasureSpec(ui.dp(140), View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        assertTrue(body.getMeasuredHeight() > 0);
        assertTrue(wrapped > body.getMeasuredHeight());
    }

    @Test public void statusPageShowsCurrentConnectionRegionBelowMetrics() {
        var context = RuntimeEnvironment.getApplication();
        context.getSharedPreferences("enrollment_state", 0).edit()
                .putString("device_id", "synthetic-region-device")
                .putString("service_region", "CN")
                .putBoolean("device_enrollment_accepted", true).commit();
        var controller = Robolectric.buildActivity(ReleaseActivity.class);
        controller.get().getPreferences(0).edit().putInt("release_console_tab", 0).commit();
        controller.create();
        try {
            var root = controller.get().getWindow().getDecorView();
            assertNotNull(text(root, "连接区域"));
            assertNotNull(text(root, "🇨🇳 CN"));
            assertNull(text(root, "httpdns-push-cn.heytapmobi.com"));
            var region = (ViewGroup) text(root, "连接区域").getParent();
            var row = (ViewGroup) region.getParent();
            assertEquals(3, row.getChildCount());
            assertSame(row.getChildAt(2), text(root, "长连接时长").getParent());
            assertNotNull(text(row.getChildAt(2), "—"));
            row.measure(View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            assertTrue(region.getMeasuredHeight() > region.getPaddingTop() + region.getPaddingBottom());
            assertEquals(region.getMeasuredHeight(), row.getChildAt(2).getMeasuredHeight());
            var notification = (ViewGroup) text(root, "近 24 小时通知").getParent();
            ((ViewGroup) notification.getParent()).measure(
                    View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            assertEquals(((ViewGroup) notification.getParent()).getChildAt(0).getMeasuredWidth(),
                    region.getMeasuredWidth());
            assertEquals(notification.getMeasuredHeight(), region.getMeasuredHeight());
            var caption = (TextView) text(root, "连接区域");
            var previousCaption = (TextView) text(root, "近 24 小时通知");
            assertEquals(previousCaption.getTextSize(), caption.getTextSize(), 0);
            assertEquals(previousCaption.getCurrentTextColor(), caption.getCurrentTextColor());
            assertEquals(previousCaption.getTypeface(), caption.getTypeface());
            assertEquals(((TextView) text(root, "●")).getCurrentTextColor(),
                    ((TextView) text(root, "◉")).getCurrentTextColor());
            assertNull(text(root, "策略规则"));
            assertNull(text(root, "仅异常断开时常驻通知"));
            assertNull(text(root, "智能折叠重复包"));
            assertNull(text(root, "关联拉起彻底切断"));
        } finally {
            controller.destroy();
        }
    }

    @Test public void registeredMetricOpensRegisteredApps() {
        var controller = Robolectric.buildActivity(ReleaseActivity.class);
        var activity = controller.get();
        activity.getPreferences(0).edit().clear().putInt("release_console_tab", 0)
                .putString("release_console_provider", "TPNS").commit();
        controller.create().start().resume().visible();
        try {
            var root = activity.getWindow().getDecorView();
            var metric = descriptionStartingWith(root, "已注册/已接入");
            assertNotNull(metric);
            metric.performClick();
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500));
            assertEquals(1, activity.getPreferences(0).getInt("release_console_tab", -1));
            assertEquals("REGISTERED",
                    activity.getPreferences(0).getString("release_console_filter", ""));
            assertFalse(activity.getPreferences(0).contains("release_console_provider"));
            assertNotNull(description(root, "应用，当前页"));
            assertNotNull(text(root, "已注册 0"));
        } finally {
            controller.pause().stop().destroy();
        }
    }

    @Test public void missingPackageAndMiniProgramDisappearAutomatically() throws Exception {
        var context = RuntimeEnvironment.getApplication();
        String app = "synthetic.missing";
        var registration = ClientRegistrationStore.state(context, app, "");
        registration.edit().putString("result", "APP_REGISTRATION_ACCEPTED")
                .putString("registration_id", "synthetic-full-registration-id").commit();
        var other = ClientRegistrationStore.state(context, app, "synthetic.mini");
        var controller = Robolectric.buildActivity(ReleaseActivity.class);
        controller.get().getPreferences(0).edit().putInt("release_console_tab", 1).commit();
        controller.create();
        try {
            var root = controller.get().getWindow().getDecorView();
            assertNull(description(root, app + "，查看应用详情"));
            assertNull(text(root, app));
            assertTrue(ReleaseDashboardState.read(context).clients.isEmpty());
            assertTrue(registration.contains("registration_id"));
            assertEquals(app, other.getString("client_package", ""));
        } finally {
            controller.destroy();
        }
    }

    @Test public void listShowsInstalledLabelAndPackageAndDetailsContainControlsAndFullId() throws Exception {
        var context = RuntimeEnvironment.getApplication();
        String app = "synthetic.client";
        String id = "synthetic-full-registration-id";
        var info = new PackageInfo();
        info.packageName = app;
        info.applicationInfo = new ApplicationInfo();
        info.applicationInfo.packageName = app;
        info.applicationInfo.nonLocalizedLabel = "测试应用";
        Shadows.shadowOf(context.getPackageManager()).installPackage(info);
        ClientRegistrationStore.state(context, app, "").edit()
                .putString("client_package", app).putString("mini_program", "")
                .putString("result", "APP_REGISTRATION_ACCEPTED")
                .putString("registration_id", id).putString("signer", "synthetic").commit();
        var match = new android.content.pm.ResolveInfo();
        match.serviceInfo = new android.content.pm.ServiceInfo();
        match.serviceInfo.packageName = app;
        match.serviceInfo.name = app + ".PushService";
        Shadows.shadowOf(context.getPackageManager()).addResolveInfoForIntent(
                new Intent(RegistrationCallbackFrame.ACTION), match);
        var edit = context.getSharedPreferences(NotificationLedger.STATE, 0).edit();
        NotificationLedger.append(context, edit, NotificationLedger.entry(app, "", "synthetic-message",
                app, 1, new NotificationPublisher.Result(context.getPackageName(), "local")));
        edit.commit();
        var controller = Robolectric.buildActivity(ReleaseActivity.class);
        var activity = controller.get();
        activity.getPreferences(0).edit().putInt("release_console_tab", 1).commit();
        controller.create();
        var root = activity.getWindow().getDecorView();
        assertNotNull(text(root, "测试应用"));
        assertNotNull(text(root, app));
        assertNull(text(root, "应用别名与主题"));
        assertNull(text(root, id));
        assertNull(text(root, "暂停推送"));
        int activeColor = ((TextView) text(root, "活跃")).getCurrentTextColor();
        var card = description(root, "测试应用，查看应用详情");
        assertNotNull(card);
        android.widget.EditText search = org.robolectric.util.ReflectionHelpers.getField(activity, "appSearch");
        search.setText("测试应用");
        assertEquals(View.VISIBLE, card.getVisibility());
        card.performClick();
        var pageTitle = (TextView) org.robolectric.util.ReflectionHelpers.getField(activity, "pageTitle");
        assertEquals("应用详情", pageTitle.getText().toString());
        var registration = (TextView) text(root, id);
        assertTrue(registration.isTextSelectable());
        assertEquals(View.VISIBLE, registration.getVisibility());
        text(root, "RegistrationID").performClick();
        assertEquals(View.GONE, registration.getVisibility());
        text(root, "RegistrationID").performClick();
        assertEquals(View.VISIBLE, registration.getVisibility());
        assertNotNull(text(root, "暂停推送"));
        assertNotNull(text(root, "以应用身份推送通知"));
        assertNull(text(root, "已检测到推送接收入口；实际可用性以应用注册和投递结果为准。"));
        assertNotNull(text(root, "通知设置"));
        assertNotNull(text(root, "失败时由推送服务发送"));
        assertNotNull(text(root, "注销后重新注册"));
        assertNotNull(text(root, "Zygisk 伪装"));
        assertNotNull(description(root, "测试应用应用图标"));
        assertEquals(activeColor, ((TextView) text(root, "活跃")).getCurrentTextColor());
        description(root, "返回").performClick();
        pageTitle = org.robolectric.util.ReflectionHelpers.getField(activity, "pageTitle");
        assertEquals("应用", pageTitle.getText().toString());
        assertNull(text(root, id));
        assertNull(text(root, "暂停推送"));
        assertNotNull(description(root, "测试应用，查看应用详情"));
        search = org.robolectric.util.ReflectionHelpers.getField(activity, "appSearch");
        assertEquals("测试应用", search.getText().toString());
    }

    @Test public void reregisterButtonDefersUnregisterAndOpensSelectedClientLauncher() throws Exception {
        var context = RuntimeEnvironment.getApplication();
        String app = "synthetic.reregister";
        String other = "synthetic.reregister.other";
        installLauncher(context, app, "重注册测试");
        ClientRegistrationStore.state(context, app, "").edit()
                .putString("client_package", app).putString("result", "APP_REGISTRATION_ACCEPTED")
                .putString("registration_id", "123456789012").putString("signer", "synthetic").commit();
        ClientRegistrationStore.state(context, other, "").edit()
                .putString("client_package", other).putString("result", "APP_REGISTRATION_ACCEPTED")
                .putString("registration_id", "210987654321").putString("signer", "synthetic").commit();
        var sdk = new android.content.pm.ResolveInfo();
        sdk.serviceInfo = new android.content.pm.ServiceInfo();
        sdk.serviceInfo.packageName = app;
        sdk.serviceInfo.name = app + ".PushService";
        Shadows.shadowOf(context.getPackageManager()).addResolveInfoForIntent(
                new Intent(RegistrationCallbackFrame.ACTION), sdk);
        var edit = context.getSharedPreferences(NotificationLedger.STATE, 0).edit();
        NotificationLedger.append(context, edit, NotificationLedger.entry(app, "", "synthetic-message",
                app, 1, new NotificationPublisher.Result(context.getPackageName(), "local")));
        edit.commit();

        var controller = Robolectric.buildActivity(ReleaseActivity.class);
        var activity = controller.get();
        activity.getPreferences(0).edit().putInt("release_console_tab", 1).commit();
        controller.create().start().resume().visible();
        try {
            var root = activity.getWindow().getDecorView();
            description(root, "重注册测试，查看应用详情").performClick();
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ReleaseUi.MOTION_PAGE_MS + 100L));
            text(root, "注销后重新注册").performClick();
            var dialog = org.robolectric.shadows.ShadowDialog.getLatestDialog();
            assertNotNull(dialog);
            var decor = dialog.getWindow().getDecorView();
            assertNotNull(text(decor, "注销后重新注册？"));
            text(decor, "继续").performClick();

            var state = ClientRegistrationStore.state(context, app, "");
            assertTrue(state.getBoolean("reregister_requested", false));
            assertTrue(ClientRegistrationStore.accepted(context, app, ""));
            assertFalse(state.getBoolean("unregistered", false));
            assertTrue(ClientRegistrationStore.accepted(context, other, ""));
            assertEquals(1, new org.json.JSONObject(context.getSharedPreferences(
                    NotificationLedger.STATE, 0).getString(NotificationLedger.KEY, "{}")).length());
            assertNotNull(text(root, "等待重新注册"));
            var launch = Shadows.shadowOf(activity).getNextStartedActivity();
            assertNotNull(launch);
            assertEquals(app, launch.getPackage());
            assertEquals(Intent.ACTION_MAIN, launch.getAction());
            assertTrue(launch.hasCategory(Intent.CATEGORY_LAUNCHER));
        } finally {
            controller.pause().stop().destroy();
        }
    }

    @Test public void logSettingsOpenFromMenuAndRetainSwitchState() {
        var controller = Robolectric.buildActivity(ReleaseActivity.class);
        var activity = controller.get();
        activity.getPreferences(0).edit().putInt("release_console_tab", 2).commit();
        controller.create().start().resume().visible();
        try {
            var root = activity.getWindow().getDecorView();
            assertNotNull(text(root, "运行日志"));
            assertNull(text(root, "记录心跳日志"));
            description(root, "更多").performClick();
            var menu = org.robolectric.shadows.ShadowDialog.getLatestDialog().getWindow().getDecorView();
            ((View) text(menu, "日志记录设置").getParent()).performClick();
            var main = Shadows.shadowOf(Looper.getMainLooper());
            main.idleFor(Duration.ofMillis(600));
            assertNotNull(text(root, "保留条数"));
            assertNotNull(text(root, "合并重复心跳"));
            description(root, "记录心跳日志，已开启，点按切换").performClick();
            assertFalse(ServiceEventLog.heartbeatEnabled(activity));
            description(root, "返回").performClick();
            main.idleFor(Duration.ofMillis(600));
            assertNotNull(text(root, "运行日志"));
            assertNull(text(root, "记录心跳日志"));
            assertFalse(ServiceEventLog.heartbeatEnabled(activity));
        } finally {
            controller.pause().stop().destroy();
        }
    }

    @Test public void switchingTabsKeepsHeaderHeightAndShowsVersionOnlyOnStatus() {
        var controller = Robolectric.buildActivity(ReleaseActivity.class);
        var activity = controller.get();
        activity.getPreferences(0).edit().putInt("release_console_tab", 0).commit();
        controller.create().start().resume().visible();
        try {
            var main = Shadows.shadowOf(Looper.getMainLooper());
            main.idleFor(Duration.ofMillis(100));
            var root = activity.getWindow().getDecorView();
            assertNotNull(text(root, "OPush 控制台"));
            View connection = org.robolectric.util.ReflectionHelpers.getField(activity, "connectionLine");
            String version = activity.getPackageName() + " · " + BuildConfig.VERSION_NAME;
            assertEquals(View.VISIBLE, connection.getVisibility());
            assertNotNull(text(connection, version));
            View body = org.robolectric.util.ReflectionHelpers.getField(activity, "body");
            int statusTop = body.getTop();
            assertTrue(statusTop > 0);
            description(root, "日志").performClick();
            main.idleFor(Duration.ofMillis(500));
            assertEquals(statusTop, body.getTop());
            assertEquals(1f, text(root, "日志").getAlpha(), .01f);
            connection = org.robolectric.util.ReflectionHelpers.getField(activity, "connectionLine");
            assertEquals(View.VISIBLE, connection.getVisibility());
            assertNotNull(description(root, "日志，当前页"));
            assertNull(text(connection, version));
            description(root, "状态").performClick();
            main.idleFor(Duration.ofMillis(500));
            assertEquals(1f, text(root, "OPush 控制台").getAlpha(), .01f);
            connection = org.robolectric.util.ReflectionHelpers.getField(activity, "connectionLine");
            assertEquals(View.VISIBLE, connection.getVisibility());
            assertNotNull(text(connection, version));
            assertEquals(statusTop, body.getTop());
        } finally {
            controller.pause().stop().destroy();
        }
    }

    @Test public void rapidNavigationUsesLatestRequestedDestination() throws Exception {
        assertRapidNavigationDestination(false);
    }

    @Test public void rapidNavigationCanReturnToPreviousTab() throws Exception {
        assertRapidNavigationDestination(true);
    }

    private void assertRapidNavigationDestination(boolean returnToAnimatingTab) throws Exception {
        var scaleMethod = android.animation.ValueAnimator.class.getDeclaredMethod("setDurationScale", float.class);
        scaleMethod.setAccessible(true);
        var getScale = android.animation.ValueAnimator.class.getDeclaredMethod("getDurationScale");
        getScale.setAccessible(true);
        float originalScale = (float) getScale.invoke(null);
        boolean originalPaused = org.robolectric.shadows.ShadowChoreographer.isPaused();
        var originalFrameDelay = org.robolectric.shadows.ShadowChoreographer.getFrameDelay();
        var controller = Robolectric.buildActivity(ReleaseActivity.class);
        var activity = controller.get();
        activity.getPreferences(0).edit().putInt("release_console_tab", 0).commit();
        controller.create().start().resume().visible();
        try {
            var main = Shadows.shadowOf(Looper.getMainLooper());
            main.idleFor(Duration.ofMillis(100));
            scaleMethod.invoke(null, 1f);
            org.robolectric.shadows.ShadowChoreographer.setPaused(true);
            org.robolectric.shadows.ShadowChoreographer.setFrameDelay(Duration.ofMillis(16));
            var root = activity.getWindow().getDecorView();
            description(root, "应用").performClick();
            main.idleFor(Duration.ofMillis(40));
            assertNotNull(org.robolectric.util.ReflectionHelpers.getField(activity, "outgoingPage"));
            description(root, "日志").performClick();
            assertNotNull(description(root, "日志，当前页"));
            description(root, returnToAnimatingTab ? "应用" : "设置").performClick();
            main.idleFor(Duration.ofMillis(500));
            assertNotNull(description(root, returnToAnimatingTab ? "应用，当前页" : "设置，当前页"));
            assertEquals(returnToAnimatingTab ? 1 : 3,
                    activity.getPreferences(0).getInt("release_console_tab", -1));
        } finally {
            scaleMethod.invoke(null, originalScale);
            controller.pause().stop().destroy();
            org.robolectric.shadows.ShadowChoreographer.setPaused(originalPaused);
            org.robolectric.shadows.ShadowChoreographer.setFrameDelay(originalFrameDelay);
        }
    }

    @Test public void logSearchRestoresHeaderAndClearsQueryAfterRapidToggle() {
        var controller = Robolectric.buildActivity(ReleaseActivity.class);
        var activity = controller.get();
        activity.getPreferences(0).edit().putInt("release_console_tab", 2).commit();
        ServiceEventLog.record(activity, "SESSION_CONNECTED");
        controller.create().start().resume().visible();
        try {
            var root = activity.getWindow().getDecorView();
            var main = Shadows.shadowOf(Looper.getMainLooper());
            main.idleFor(Duration.ofMillis(500));
            var find = description(root, "搜索");
            find.performClick();
            var cancel = text(root, "取消");
            var editor = (ViewGroup) cancel.getParent();
            var input = (android.widget.EditText) editor.getChildAt(0);
            input.setText("nonexistent-event");
            cancel.performClick();
            find.performClick();
            main.idleFor(Duration.ofMillis(500));
            assertTrue(input.isShown());
            assertEquals("", input.getText().toString());
            assertEquals("搜索事件、应用或包名", input.getHint().toString());
            activity.onBackPressed();
            main.idleFor(Duration.ofMillis(500));
            assertTrue(find.isShown());
            assertFalse(input.isShown());
        } finally {
            controller.pause().stop().destroy();
        }
    }

    @Test public void logsMenuOffersTextAndDiagnosticZip() {
        var controller = Robolectric.buildActivity(ReleaseActivity.class);
        var activity = controller.get();
        activity.getPreferences(0).edit().putInt("release_console_tab", 2).commit();
        ServiceEventLog.record(activity, "UI_PING_REQUESTED");
        controller.create();
        try {
            var root = activity.getWindow().getDecorView();
            assertNull(text(root, "导出诊断包"));
            description(root, "更多").performClick();
            var window = org.robolectric.shadows.ShadowDialog.getLatestDialog().getWindow();
            assertEquals(R.style.ReleaseLogMenuAnimation, window.getAttributes().windowAnimations);
            var menu = window.getDecorView();
            for (String title : java.util.List.of("日志记录设置", "查看原始日志", "导出日志（TXT）", "导出诊断包", "清空日志")) {
                var label = (TextView) text(menu, title);
                assertNotNull(title, label.getCompoundDrawablesRelative()[0]);
                int color = title.equals("清空日志") ? R.color.opush_log_clear : R.color.opush_ink;
                assertEquals(title, activity.getColor(color), label.getCurrentTextColor());
            }
            ((View) text(menu, "导出诊断包").getParent()).performClick();
            var intent = Shadows.shadowOf(activity).getNextStartedActivityForResult().intent;
            assertEquals(Intent.ACTION_CREATE_DOCUMENT, intent.getAction());
            assertEquals("application/zip", intent.getType());
        } finally {
            controller.destroy();
        }
    }

    @Test public void partialLogSelectionSurvivesRefreshUntilDeselected() {
        var controller = Robolectric.buildActivity(ReleaseActivity.class);
        var activity = controller.get();
        activity.getPreferences(0).edit().putInt("release_console_tab", 2).commit();
        ServiceEventLog.record(activity, "UI_PING_REQUESTED");
        controller.create().start().resume().visible();
        try {
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            var root = activity.getWindow().getDecorView();
            activity.openLogPage(ReleaseLogs.Page.RAW);
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(600));
            var logs = selectable(root);
            assertNotNull(logs);
            var down = android.view.MotionEvent.obtain(0, 0,
                    android.view.MotionEvent.ACTION_DOWN, 10, 10, 0);
            logs.dispatchTouchEvent(down);
            down.recycle();
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2));
            assertSame(logs, selectable(root));
            var up = android.view.MotionEvent.obtain(0, 2000,
                    android.view.MotionEvent.ACTION_UP, 10, 10, 0);
            logs.dispatchTouchEvent(up);
            up.recycle();
            Selection.setSelection((Spannable) logs.getText(), 2, 6);
            String before = logs.getText().toString();
            ServiceEventLog.record(activity, "UI_ICON_REFRESH_REQUESTED");
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(5));
            assertSame(logs, selectable(root));
            assertEquals(2, logs.getSelectionStart());
            assertEquals(6, logs.getSelectionEnd());
            assertEquals(before, logs.getText().toString());
            Selection.removeSelection((Spannable) logs.getText());
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2));
            assertEquals(ServiceEventLog.read(activity), selectable(root).getText().toString());
        } finally {
            controller.pause().stop().destroy();
        }
    }

    @Test public void zygiskEditorUsesVisualAppListAndSavesSelection() throws Exception {
        var context = RuntimeEnvironment.getApplication();
        String app = "synthetic.zygisk";
        var info = new PackageInfo();
        info.packageName = app;
        info.applicationInfo = new ApplicationInfo();
        info.applicationInfo.packageName = app;
        info.applicationInfo.nonLocalizedLabel = "Zygisk 测试应用";
        info.applicationInfo.flags = 0;
        var activityInfo = new android.content.pm.ActivityInfo();
        activityInfo.packageName = app;
        activityInfo.name = app + ".MainActivity";
        activityInfo.applicationInfo = info.applicationInfo;
        var match = new android.content.pm.ResolveInfo();
        match.activityInfo = activityInfo;
        var manager = Shadows.shadowOf(context.getPackageManager());
        manager.installPackage(info);
        manager.addResolveInfoForIntent(new Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER), match);
        context.getSharedPreferences("zygisk_targets", 0).edit()
                .putString("value", app + "\n").commit();

        var controller = Robolectric.buildActivity(ReleaseActivity.class);
        var activity = controller.get();
        activity.getPreferences(0).edit().putInt("release_console_tab", 3).commit();
        controller.create();
        try {
            var root = activity.getWindow().getDecorView();
            assertNull(text(root, "仅异常断开时常驻通知"));
            assertNull(text(root, "五秒重复包折叠"));
            assertNull(text(root, "关联拉起切断"));
            ReleaseSettingsLayoutTest.open(root, "高级设置", "Zygisk 目标应用");
            var dialog = org.robolectric.shadows.ShadowDialog.getLatestDialog();
            assertNotNull(dialog);
            assertTrue(dialog.isShowing());
            var worker = (java.util.concurrent.ExecutorService)
                    org.robolectric.util.ReflectionHelpers.getField(activity, "zygiskWorker");
            worker.submit(() -> {}).get(5, java.util.concurrent.TimeUnit.SECONDS);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            var decor = dialog.getWindow().getDecorView();
            assertNotNull(text(decor, "Zygisk 目标应用"));
            assertNotNull(text(decor, "Zygisk 测试应用"));
            assertNotNull(text(decor, app));
            assertNotNull(text(decor, "已选择 1 个应用"));
            assertNull(text(decor, "每行一个应用包名"));
            assertNull(text(decor, "选择需要伪装制造商的应用。Root 不可用时仅保存本地草稿；"
                    + "保存后重启目标应用进程生效。"));
            assertNull(text(decor, "正在读取应用列表与 Zygisk 配置…"));
            assertNotNull(description(decor, "关闭 Zygisk 目标应用"));
            var toggle = description(decor, "Zygisk 测试应用，Zygisk 伪装，已开启");
            assertNotNull(toggle);
            toggle.performClick();
            assertNotNull(text(decor, "已选择 0 个应用"));

            var search = findInput(decor);
            assertNotNull(search);
            search.setText("no-match");
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertNull(text(decor, "Zygisk 测试应用"));
            assertNotNull(text(decor, "没有匹配的应用"));
            search.setText("");
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            toggle = description(decor, "Zygisk 测试应用，Zygisk 伪装，已关闭");
            assertNotNull(toggle);
            toggle.performClick();
            assertNotNull(text(decor, "已选择 1 个应用"));

            text(decor, "保存").performClick();
            worker.submit(() -> {}).get(5, java.util.concurrent.TimeUnit.SECONDS);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertFalse(dialog.isShowing());
            assertTrue(ZygiskTargetManager.read(activity).contains(app));
        } finally {
            controller.pause().stop().destroy();
        }
    }

    @Test public void zygiskEditorHeaderCloseDismissesDialog() {
        var controller = Robolectric.buildActivity(ReleaseActivity.class);
        var activity = controller.get();
        activity.getPreferences(0).edit().putInt("release_console_tab", 3).commit();
        controller.create();
        try {
            ReleaseSettingsLayoutTest.open(activity.getWindow().getDecorView(), "高级设置", "Zygisk 目标应用");
            var dialog = org.robolectric.shadows.ShadowDialog.getLatestDialog();
            assertNotNull(dialog);
            assertTrue(dialog.isShowing());
            var close = description(dialog.getWindow().getDecorView(),
                    "关闭 Zygisk 目标应用");
            assertNotNull(close);
            close.performClick();
            assertFalse(dialog.isShowing());
        } finally {
            controller.pause().stop().destroy();
        }
    }

    private static TextView selectable(View view) {
        if (view instanceof TextView text && text.isTextSelectable()) return text;
        if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                var match = selectable(group.getChildAt(i));
                if (match != null) return match;
            }
        }
        return null;
    }

    private static void installLauncher(android.content.Context context, String app, String label) {
        var info = new PackageInfo();
        info.packageName = app;
        info.applicationInfo = new ApplicationInfo();
        info.applicationInfo.packageName = app;
        info.applicationInfo.nonLocalizedLabel = label;
        var launcher = new android.content.pm.ActivityInfo();
        launcher.packageName = app;
        launcher.name = app + ".MainActivity";
        launcher.applicationInfo = info.applicationInfo;
        info.activities = new android.content.pm.ActivityInfo[]{launcher};
        var manager = Shadows.shadowOf(context.getPackageManager());
        manager.installPackage(info);
        var resolved = new android.content.pm.ResolveInfo();
        resolved.activityInfo = launcher;
        resolved.resolvePackageName = app;
        manager.addResolveInfoForIntent(new Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER).setPackage(app), resolved);
    }

    private static View text(View view, String value) {
        return find(view, value, false);
    }

    private static View description(View view, String value) {
        return find(view, value, true);
    }

    private static View descriptionStartingWith(View view, String value) {
        var description = view.getContentDescription();
        if (description != null && description.toString().startsWith(value)) return view;
        if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                var match = descriptionStartingWith(group.getChildAt(i), value);
                if (match != null) return match;
            }
        }
        return null;
    }

    private static android.widget.EditText findInput(View view) {
        if (view instanceof android.widget.EditText input) return input;
        if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                var match = findInput(group.getChildAt(i));
                if (match != null) return match;
            }
        }
        return null;
    }

    private static View find(View view, String value, boolean description) {
        CharSequence actual = description ? view.getContentDescription()
                : ReleaseSettingsLayoutTest.displayedText(view);
        if (actual != null && value.contentEquals(actual)) return view;
        if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                var match = find(group.getChildAt(i), value, description);
                if (match != null) return match;
            }
        }
        return null;
    }
}
