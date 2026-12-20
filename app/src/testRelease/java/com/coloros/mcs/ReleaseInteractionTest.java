package com.coloros.mcs;

import static org.junit.Assert.*;
import android.os.Looper;
import android.provider.Settings;
import android.view.View;
import android.view.ViewGroup;
import com.google.android.material.materialswitch.MaterialSwitch;
import java.time.Duration;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import org.robolectric.util.ReflectionHelpers;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 32)
@LooperMode(LooperMode.Mode.PAUSED)
public class ReleaseInteractionTest {
    @Test public void switchPersistsImmediatelyAndKeepsItsMovingThumbUntilAnimationEnds() throws Exception {
        withSettings(1f, true, activity -> {
            var root = activity.getWindow().getDecorView();
            var toggle = colorSwitch(root);
            assertFalse(toggle.isChecked());
            toggle.performClick();
            assertTrue(NotificationIconCatalog.colorizeEnabled(activity));
            assertSame(toggle, colorSwitch(root));
            assertTrue(toggle.hasTransientState());
            var main = Shadows.shadowOf(Looper.getMainLooper());
            main.idleFor(Duration.ofMillis(80));
            assertSame(toggle, colorSwitch(root));
            float position = ReflectionHelpers.getField(toggle, "mThumbPosition");
            assertTrue("Thumb position=" + position + ", laidOut=" + toggle.isLaidOut(), position > 0f && position < 1f);
            main.idleFor(Duration.ofMillis(300));
            assertNotSame(toggle, colorSwitch(root));
            assertTrue(colorSwitch(root).isChecked());
        });
    }

    @Test public void systemDisabledAnimationsDoNotDelaySwitchRefresh() throws Exception {
        withSettings(0f, true, activity -> {
            var root = activity.getWindow().getDecorView();
            var toggle = colorSwitch(root);
            toggle.performClick();
            assertTrue(NotificationIconCatalog.colorizeEnabled(activity));
            assertFalse(toggle.hasTransientState());
            assertNotSame(toggle, colorSwitch(root));
        });
    }

    @Test public void navigationIsNotBlankWhenLeavingAnAnimatingSwitch() throws Exception {
        withSettings(1f, true, activity -> {
            var root = activity.getWindow().getDecorView();
            colorSwitch(root).performClick();
            activity.onBackPressed();
            var status = description(root, "状态");
            status.performClick();
            assertEquals(android.view.HapticFeedbackConstants.CLOCK_TICK,
                    Shadows.shadowOf(status).lastHapticFeedbackPerformed());
            assertNotNull(text(root, "连接区域"));
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500));
            assertNotNull(description(root, "状态，当前页"));
        });
    }

    @Test public void tappingCurrentNavigationPageDoesNotRequestHapticFeedback() throws Exception {
        withSettings(1f, false, activity -> {
            var current = description(activity.getWindow().getDecorView(), "设置，当前页");
            int before = Shadows.shadowOf(current).lastHapticFeedbackPerformed();
            current.performClick();
            assertEquals(before, Shadows.shadowOf(current).lastHapticFeedbackPerformed());
        });
    }

    private void withSettings(float scale, boolean openIcons, Check check) throws Exception {
        var animator = android.animation.ValueAnimator.class;
        var getScale = animator.getDeclaredMethod("getDurationScale");
        var setScale = animator.getDeclaredMethod("setDurationScale", float.class);
        getScale.setAccessible(true); setScale.setAccessible(true);
        float originalScale = (float) getScale.invoke(null);
        boolean paused = org.robolectric.shadows.ShadowChoreographer.isPaused();
        var delay = org.robolectric.shadows.ShadowChoreographer.getFrameDelay();
        var controller = Robolectric.buildActivity(ReleaseActivity.class);
        var activity = controller.get();
        activity.getPreferences(0).edit().putInt("release_console_tab", 3).commit();
        NotificationIconCatalog.setMode(activity, NotificationIconCatalog.Mode.ANIP);
        NotificationIconCatalog.setColorizeEnabled(activity, false);
        Settings.Global.putFloat(activity.getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, scale);
        controller.create().start().resume().visible();
        try {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100));
            var root = activity.getWindow().getDecorView();
            if (openIcons) ReleaseSettingsLayoutTest.open(root, "通知图标");
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(
                    Duration.ofMillis(ReleaseUi.MOTION_PAGE_MS + 120L));
            root.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY));
            root.layout(0, 0, 1080, 1920);
            org.robolectric.shadows.ShadowChoreographer.setPaused(true);
            org.robolectric.shadows.ShadowChoreographer.setFrameDelay(Duration.ofMillis(16));
            setScale.invoke(null, scale);
            check.run(activity);
        } finally {
            controller.pause().stop().destroy();
            setScale.invoke(null, originalScale);
            org.robolectric.shadows.ShadowChoreographer.setPaused(paused);
            org.robolectric.shadows.ShadowChoreographer.setFrameDelay(delay);
        }
    }

    private MaterialSwitch colorSwitch(View view) {
        return (MaterialSwitch) description(view, "图标着色，已关闭，点按切换", "图标着色，已开启，点按切换");
    }
    private View description(View view, String... values) {
        for (String value : values) if (value.contentEquals(view.getContentDescription() == null ? "" : view.getContentDescription())) return view;
        if (view instanceof ViewGroup group) for (int i = 0; i < group.getChildCount(); i++) {
            var found = description(group.getChildAt(i), values);
            if (found != null) return found;
        }
        return null;
    }
    private View text(View view, String value) {
        if (view instanceof android.widget.TextView text && value.contentEquals(text.getText())) return view;
        if (view instanceof ViewGroup group) for (int i = 0; i < group.getChildCount(); i++) {
            var found = text(group.getChildAt(i), value);
            if (found != null) return found;
        }
        return null;
    }
    private interface Check { void run(ReleaseActivity activity) throws Exception; }
}
