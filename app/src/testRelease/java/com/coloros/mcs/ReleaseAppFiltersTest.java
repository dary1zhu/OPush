package com.coloros.mcs;

import static org.junit.Assert.*;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.ResolveInfo;
import android.content.pm.ServiceInfo;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 32)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
public class ReleaseAppFiltersTest {
    @Test public void statusRowAndProviderRowToggleIndependentlyWithoutAnAllChip() throws Exception {
        var controller = Robolectric.buildActivity(ReleaseActivity.class);
        var activity = controller.get();
        var pm = Shadows.shadowOf(activity.getPackageManager());
        for (String app : new String[]{"synthetic.tpns", "synthetic.unknown"}) {
            var info = new PackageInfo();
            info.packageName = app;
            var service = new ServiceInfo();
            service.packageName = app;
            service.name = app.endsWith("tpns") ? "com.tencent.android.tpush.service.XGPushService"
                    : "synthetic.unknown.PushService";
            info.services = new ServiceInfo[]{service};
            pm.installPackage(info);
            var match = new ResolveInfo();
            match.serviceInfo = service;
            pm.addResolveInfoForIntent(new Intent(RegistrationCallbackFrame.ACTION), match);
        }
        var prefs = activity.getPreferences(0);
        prefs.edit().clear().putInt("release_console_tab", 1).commit();
        controller.create().start().resume().visible();
        try {
            var root = activity.getWindow().getDecorView();
            var active = text(root, "已注册 0");
            var unregistered = text(root, "未注册 2");
            assertSame(active.getParent(), unregistered.getParent());
            assertSame(active.getParent(), text(root, "已暂停 0").getParent());
            assertSame(active.getParent(), text(root, "通知关闭 0").getParent());
            assertNull(text(root, "全部 2"));
            assertNotSame(active.getParent(), text(root, "TPNS 1").getParent());
            for (int width : new int[]{360, 390, 480}) {
                int pixels = Math.round(width * activity.getResources().getDisplayMetrics().density);
                int height = Math.round(844 * activity.getResources().getDisplayMetrics().density);
                root.measure(View.MeasureSpec.makeMeasureSpec(pixels, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
                root.layout(0, 0, pixels, height);
                assertEquals(active.getTop(), text(root, "通知关闭 0").getTop());
                assertTrue(active.getWidth() < text(root, "通知关闭 0").getWidth());
                assertTrue(text(root, "TPNS 1").getWidth() < text(root, "未识别 1").getWidth());
                assertTrue(text(root, "通知关闭 0").getRight()
                        <= ((View) active.getParent().getParent()).getWidth());
                var image = android.graphics.Bitmap.createBitmap(pixels, height,
                        android.graphics.Bitmap.Config.ARGB_8888);
                root.draw(new android.graphics.Canvas(image));
                var output = new java.io.File("build/reports/app-filters-" + width + ".png");
                output.getParentFile().mkdirs();
                try (var stream = new java.io.FileOutputStream(output)) {
                    assertTrue(image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, stream));
                }
                image.recycle();
            }
            android.widget.EditText search = org.robolectric.util.ReflectionHelpers.getField(activity, "appSearch");
            search.setText(" UNKNOWN ");
            org.robolectric.util.ReflectionHelpers.callInstanceMethod(activity, "render");
            assertSame(search, org.robolectric.util.ReflectionHelpers.getField(activity, "appSearch"));
            assertSame(active, text(root, "已注册 0"));
            assertFalse(text(root, "synthetic.tpns").isShown());
            assertTrue(text(root, "synthetic.unknown").isShown());
            text(root, "TPNS 1").performClick();
            assertTrue(text(root, "没有匹配的应用").isShown());
            search.setText("TPNS");
            assertTrue(text(root, "synthetic.tpns").isShown());
            assertNull(text(root, "synthetic.unknown"));
            search.setText("");
            text(root, "已注册 0").performClick();
            assertTrue(text(root, "没有匹配的应用").isShown());
            text(root, "已注册 0").performClick();
            assertFalse(text(root, "没有匹配的应用").isShown());
            assertEquals("ALL", prefs.getString("release_console_filter", ""));
            assertNotNull(text(root, "synthetic.tpns"));
            assertNull(text(root, "synthetic.unknown"));
            text(root, "TPNS 1").performClick();
            assertNotNull(text(root, "synthetic.tpns"));
            assertNotNull(text(root, "synthetic.unknown"));
        } finally {
            controller.pause().stop().destroy();
        }
    }

    @Test public void legacyActiveSelectionRestoresAsRegistered() {
        var controller = Robolectric.buildActivity(ReleaseActivity.class);
        var activity = controller.get();
        activity.getPreferences(0).edit().putInt("release_console_tab", 1)
                .putString("release_console_filter", "ACTIVE").commit();
        controller.create().start().resume().visible();
        try {
            var root = activity.getWindow().getDecorView();
            assertNotNull(text(root, "已注册 0"));
            text(root, "已注册 0").performClick();
            assertEquals("ALL", activity.getPreferences(0).getString("release_console_filter", ""));
        } finally { controller.pause().stop().destroy(); }
    }

    private View text(View view, String label) {
        if (view instanceof TextView text && label.contentEquals(text.getText())) return view;
        if (view instanceof ViewGroup group) for (int i = 0; i < group.getChildCount(); i++) {
            var found = text(group.getChildAt(i), label);
            if (found != null) return found;
        }
        return null;
    }
}
