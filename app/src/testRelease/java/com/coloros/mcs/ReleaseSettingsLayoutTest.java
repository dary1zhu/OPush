package com.coloros.mcs;

import static org.junit.Assert.*;

import android.view.View;
import android.view.ViewGroup;
import android.widget.CompoundButton;
import android.widget.TextView;
import java.util.function.Predicate;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 32)
public class ReleaseSettingsLayoutTest {
    @Test public void categoriesKeepControlsOnTheirOwnPages() {
        var controller = Robolectric.buildActivity(ReleaseActivity.class);
        var activity = controller.get();
        activity.getPreferences(0).edit().putInt("release_console_tab", 3).commit();
        controller.setup();
        try {
            var root = activity.getWindow().getDecorView();
            var status = org.robolectric.util.ReflectionHelpers.<TextView>getField(activity, "headerStatus");
            assertNotNull(text(root, "设置"));
            assertEquals(View.VISIBLE, ((View) status.getParent()).getVisibility());
            assertNotNull(text(root, "设备与权限"));
            assertNotNull(text(root, "外观"));
            assertNotNull(text(root, NotificationIconCatalog.mode(activity).label));
            assertNull(text(root, BuildConfig.VERSION_NAME));
            assertEquals(1, count(root, "推送服务"));
            assertNull(text(root, "更新图标库"));
            assertNull(text(root, "通知委托"));
            open(root, "设备与权限");
            settleMotion();
            status = org.robolectric.util.ReflectionHelpers.getField(activity, "headerStatus");
            assertEquals(View.GONE, ((View) status.getParent()).getVisibility());
            assertNotNull(text(root, "服务必需"));
            assertNotNull(text(root, "基础权限"));
            assertNotNull(text(root, "扩展权限"));
            assertNotNull(text(root, "Root 权限"));
            assertNotNull(text(root, "未检查"));
            assertNotNull(text(root, "电池优化"));
            assertNotNull(text(root, "通知权限"));
            assertNull(text(root, "推送服务"));
            assertNull(text(root, "通知委托"));
            open(root, "设备登记");
            assertNotNull(text(root, "连接区域"));
            activity.onBackPressed();
            settleMotion();
            assertNotNull(text(root, "通知权限"));
            activity.onBackPressed();
            settleMotion();
            open(root, "高级设置");
            assertNotNull(text(root, "通知委托"));
            assertNotNull(text(root, "Root"));
            assertNotNull(text(root, "Zygisk 目标应用"));
            View model = text(root, "伪装机型");
            assertNotNull(model);
            while (!model.isClickable()) model = (View) model.getParent();
            assertFalse(model.isEnabled());
            assertNull(text(root, "重新配置"));
            activity.onBackPressed();
            settleMotion();
            open(root, "关于");
            assertNotNull(text(root, "版本"));
            assertNotNull(text(root, "兼容 SDK 版本"));
            assertEquals(android.view.Gravity.CENTER,
                    ((TextView) text(root, "OPush")).getGravity() & android.view.Gravity.CENTER);
            assertNotNull(text(root, BuildConfig.VERSION_NAME));
            var versionLabel = (TextView) text(root, "版本");
            var versionValue = (TextView) text(root, BuildConfig.VERSION_NAME);
            assertNotEquals(versionLabel.getCurrentTextColor(), versionValue.getCurrentTextColor());
            assertTrue(versionValue.getTextSize() < versionLabel.getTextSize());
            assertFalse(versionValue.getTypeface() != null && versionValue.getTypeface().isBold());
            assertNotNull(text(root, "致谢"));
            assertNotNull(text(root, "Android 通知图标适配计划"));
            assertNotNull(text(root, "应用图标设计规划"));
            assertGithubLink(activity, root, "项目主页", "walkonbothsides/OPush");
            assertGithubLink(activity, root, "NihilityT/MiPushFramework", "NihilityT/MiPushFramework");
            assertGithubLink(activity, root, "magisk317/MiPushFramework", "magisk317/MiPushFramework");
            assertGithubLink(activity, root, "Mangi-11", "Mangi-11");
            assertGithubLink(activity, root, "HMSPush", "fei-ke/HMSPush");
            assertGithubLink(activity, root, "Android Notification Icon Project (ANIP)",
                    "BetterAndroid/android-notification-icon-project");
            assertGithubLink(activity, root, "toorux", "toorux?tab=repositories");
            assertGithubLink(activity, root, "Material Components for Android",
                    "material-components/material-components-android");
            assertGithubLink(activity, root, "Geist", "vercel/geist-font");
        } finally {
            controller.pause().stop().destroy();
        }
    }

    private static void assertGithubLink(ReleaseActivity activity, View root, String title, String path) {
        open(root, title);
        var intent = org.robolectric.Shadows.shadowOf(activity).getNextStartedActivity();
        assertNotNull(title, intent);
        assertEquals(android.content.Intent.ACTION_VIEW, intent.getAction());
        assertEquals("https://github.com/" + path, intent.getDataString());
    }

    @Test public void homeServiceSwitchControlsServiceState() {
        var controller = Robolectric.buildActivity(ReleaseActivity.class);
        var activity = controller.get();
        activity.getPreferences(0).edit().putInt("release_console_tab", 3).commit();
        activity.getSharedPreferences(ReleaseServiceController.STATE, 0).edit()
                .putBoolean("enabled", true).commit();
        controller.setup();
        try {
            var root = activity.getWindow().getDecorView();
            var toggle = toggle(root, "推送服务");
            assertNotNull(toggle);
            assertTrue(toggle.isChecked());

            toggle.performClick();

            assertFalse(activity.getSharedPreferences(ReleaseServiceController.STATE, 0)
                    .getBoolean("enabled", true));
            assertFalse(((CompoundButton) toggle(root, "推送服务")).isChecked());
        } finally {
            controller.pause().stop().destroy();
        }
    }

    @Test public void recreatingPreservesSubpageAndItsBackDestination() {
        var controller = Robolectric.buildActivity(ReleaseActivity.class);
        controller.get().getPreferences(0).edit().putInt("release_console_tab", 3).commit();
        controller.setup();
        try {
            open(controller.get().getWindow().getDecorView(), "通知图标", "图标库");
            controller.recreate();
            var activity = controller.get();
            var root = activity.getWindow().getDecorView();
            assertNotNull(text(root, "下载线路"));
            open(root, "返回");
            assertNotNull(text(root, "预览其他应用"));
            assertNotNull(text(root, "推送通知预览"));
            assertNull(text(root, "下载线路"));
            activity.onBackPressed();
            assertNotNull(text(root, "设备与权限"));
        } finally {
            controller.pause().stop().destroy();
        }
    }

    static void open(View root, String... destinations) {
        for (String destination : destinations) {
            var target = find(root, view -> {
                var name = view.getContentDescription();
                return view.isClickable() && name != null
                        && (destination.contentEquals(name) || name.toString().startsWith(destination + "，"));
            });
            assertNotNull(destination, target);
            assertTrue(target.performClick());
        }
    }

    static void settleMotion() {
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(
                java.time.Duration.ofMillis(ReleaseUi.MOTION_PAGE_MS + 120L));
    }

    static CharSequence displayedText(View view) {
        if (view instanceof org.tiqian.android.view.CjkTextView body) return body.getContent().getContent().getText();
        return view instanceof TextView text ? text.getText() : "";
    }

    private static View text(View root, String value) {
        return find(root, view -> value.contentEquals(displayedText(view)));
    }

    private static CompoundButton toggle(View root, String value) {
        var view = find(root, candidate -> candidate instanceof CompoundButton
                && candidate.getContentDescription() != null
                && candidate.getContentDescription().toString().startsWith(value + "，"));
        return (CompoundButton) view;
    }

    static int count(View view, String value) {
        int total = value.contentEquals(displayedText(view)) ? 1 : 0;
        if (view instanceof ViewGroup group) {
            for (int index = 0; index < group.getChildCount(); index++)
                total += count(group.getChildAt(index), value);
        }
        return total;
    }

    private static View find(View view, Predicate<View> matches) {
        if (view.getVisibility() != View.VISIBLE) return null;
        if (matches.test(view)) return view;
        if (view instanceof ViewGroup group) {
            for (int index = 0; index < group.getChildCount(); index++) {
                var result = find(group.getChildAt(index), matches);
                if (result != null) return result;
            }
        }
        return null;
    }
}
