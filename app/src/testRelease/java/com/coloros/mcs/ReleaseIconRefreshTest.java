package com.coloros.mcs;

import static org.junit.Assert.*;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 32)
public class ReleaseIconRefreshTest {
    @Test public void removedStatusRowsStayGoneAndProxyDialogsUseAppStyle() {
        ReflectionHelpers.setStaticField(NotificationIconCatalog.class, "current", null);
        var controller = Robolectric.buildActivity(ReleaseActivity.class);
        var activity = controller.get();
        activity.getPreferences(0).edit().putInt("release_console_tab", 3).commit();
        activity.getSharedPreferences(NotificationIconCatalog.STATE, 0).edit()
                .putString("status", "updating").putString("detail", "fetch: TimeoutException").commit();
        controller.create().start().resume().visible();
        try {
            var root = activity.getWindow().getDecorView();
            ReleaseSettingsLayoutTest.open(root, "通知图标", "图标库");
            assertNotNull(text(root, "更新状态"));
            assertNull(text(root, "上次更新已中断，可重试"));
            assertNotNull(text(root, "更新中断"));
            assertNull(text(root, "fetch: TimeoutException"));
            assertNull(text(root, "ANIP 图标匹配"));
            assertNull(text(root, "按包名匹配，无需应用列表授权"));
            assertNull(text(root, "应用列表权限"));
            assertTrue(text(root, "更新图标库").isEnabled());
            ReleaseSettingsLayoutTest.open(root, "下载线路");
            var choice = org.robolectric.shadows.ShadowDialog.getLatestDialog();
            assertNotNull(choice);
            description(choice.getWindow().getDecorView(), "gh-proxy.com").performClick();
            assertEquals("https://gh-proxy.com", NotificationIconCatalog.proxy(activity));
            ReleaseSettingsLayoutTest.open(root, "下载线路");
            choice = org.robolectric.shadows.ShadowDialog.getLatestDialog();
            description(choice.getWindow().getDecorView(), "自定义").performClick();
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            var custom = org.robolectric.shadows.ShadowDialog.getLatestDialog();
            var input = findInput(custom.getWindow().getDecorView());
            assertNotNull(input);
            input.setText("https://example.com/proxy/");
            text(custom.getWindow().getDecorView(), "保存").performClick();
            assertEquals("https://example.com/proxy", NotificationIconCatalog.proxy(activity));
        } finally {
            controller.pause().stop().destroy();
        }
    }

    private android.widget.EditText findInput(View view) {
        if (view instanceof android.widget.EditText input) return input;
        if (view instanceof ViewGroup group) for (int i = 0; i < group.getChildCount(); i++) {
            var found = findInput(group.getChildAt(i));
            if (found != null) return found;
        }
        return null;
    }

    private View description(View view, String value) {
        var description = view.getContentDescription();
        if (description != null && value.contentEquals(description)) return view;
        if (view instanceof ViewGroup group) for (int i = 0; i < group.getChildCount(); i++) {
            var found = description(group.getChildAt(i), value);
            if (found != null) return found;
        }
        return null;
    }

    private TextView text(View view, String value) {
        if (view instanceof TextView text && value.contentEquals(text.getText())) return text;
        if (view instanceof ViewGroup group) for (int i = 0; i < group.getChildCount(); i++) {
            var found = text(group.getChildAt(i), value);
            if (found != null) return found;
        }
        return null;
    }
}
