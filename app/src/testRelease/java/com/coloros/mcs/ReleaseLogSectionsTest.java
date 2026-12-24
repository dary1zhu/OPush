package com.coloros.mcs;

import static org.junit.Assert.*;
import android.animation.ValueAnimator;
import android.graphics.drawable.LayerDrawable;
import android.os.Looper;
import android.provider.Settings;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import java.time.Duration;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowChoreographer;
import org.robolectric.util.ReflectionHelpers;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 32)
public class ReleaseLogSectionsTest {
    @Test public void sharedPillProgressReversesWithoutJumpAndCoalescesRefresh() throws Exception {
        var controller = Robolectric.buildActivity(ReleaseActivity.class);
        var activity = controller.get();
        activity.getPreferences(0).edit().putInt("release_console_tab", 2).commit();
        ServiceEventLog.record(activity, "SESSION_CONNECTED");
        var scale = ValueAnimator.class.getDeclaredMethod("setDurationScale", float.class);
        scale.setAccessible(true);
        var getScale = ValueAnimator.class.getDeclaredMethod("getDurationScale");
        getScale.setAccessible(true);
        float oldScale = (float) getScale.invoke(null);
        float oldSetting = Settings.Global.getFloat(activity.getContentResolver(),
                Settings.Global.ANIMATOR_DURATION_SCALE, 1f);
        boolean oldPaused = ShadowChoreographer.isPaused();
        var oldDelay = ShadowChoreographer.getFrameDelay();
        controller.create().start().resume().visible();
        try {
            var main = Shadows.shadowOf(Looper.getMainLooper());
            main.idleFor(Duration.ofMillis(100));
            Settings.Global.putFloat(activity.getContentResolver(),
                    Settings.Global.ANIMATOR_DURATION_SCALE, 1f);
            scale.invoke(null, 1f);
            ShadowChoreographer.setPaused(true);
            ShadowChoreographer.setFrameDelay(Duration.ofMillis(16));

            ReleaseLogs logs = ReflectionHelpers.getField(activity, "logs");
            RadioGroup selector = ReflectionHelpers.getField(logs, "sectionSelector");
            FrameLayout deck = ReflectionHelpers.getField(logs, "sections");
            View timeline = deck.getChildAt(0);
            ScrollView diagnostics = (ScrollView) deck.getChildAt(1);
            var body = (LinearLayout) diagnostics.getChildAt(0);
            ListView list = ReflectionHelpers.getField(logs, "list");
            layout(activity);
            assertTrue(selector.getChildAt(0).getWidth() > 0);
            assertTrue(deck.getHeight() > 0);
            assertEquals(View.VISIBLE, timeline.getVisibility());
            assertEquals(View.INVISIBLE, diagnostics.getVisibility());

            selector.getChildAt(1).performClick();
            ValueAnimator first = animator(logs, selector);
            assertEquals(ReleaseUi.SEGMENT_DURATION_MS, first.getDuration());
            first.setCurrentPlayTime(100);
            float halfway = assertSynchronized(selector, timeline, diagnostics);
            assertTrue("Animation must be in flight: " + halfway, halfway > 0f && halfway < 1f);
            assertEquals(View.VISIBLE, timeline.getVisibility());
            assertEquals(View.VISIBLE, diagnostics.getVisibility());
            assertEquals(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS,
                    timeline.getImportantForAccessibility());
            var down = MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, 4, 4, 0);
            try { assertTrue(deck.onInterceptTouchEvent(down)); }
            finally { down.recycle(); }

            View firstCard = body.getChildAt(1);
            assertNotNull(firstCard);
            String originalHeadline = ReleaseDashboardState.read(activity).connectionHeadline();
            var oldHeadline = text(firstCard, originalHeadline);
            assertNotNull(oldHeadline);
            ServiceEventLog.record(activity, "UI_ICON_REFRESH_REQUESTED");
            activity.getSharedPreferences(ReleaseServiceController.STATE, 0).edit()
                    .putBoolean("enabled", true).commit();
            activity.getSharedPreferences(CnSessionService.STATE, 0).edit()
                    .putString("phase", "BACKOFF").putBoolean("message_blocked", false).commit();
            logs.refresh(ReleaseDashboardState.read(activity));
            assertSame("No diagnostic rebuild mid-motion", firstCard, body.getChildAt(1));
            assertTrue(originalHeadline.contentEquals(oldHeadline.getText()));

            selector.getChildAt(0).performClick();
            assertEquals(halfway, assertSynchronized(selector, timeline, diagnostics), .02f);
            ValueAnimator returning = animator(logs, selector);
            assertNotSame(first, returning);
            returning.setCurrentPlayTime(80);
            float reverse = assertSynchronized(selector, timeline, diagnostics);
            assertTrue("Reverse should continue from the live position", reverse < halfway);
            selector.getChildAt(1).performClick();
            assertEquals(reverse, assertSynchronized(selector, timeline, diagnostics), .02f);
            animator(logs, selector).end();
            assertEquals(1f, assertSynchronized(selector, timeline, diagnostics), .01f);
            assertEquals(View.INVISIBLE, timeline.getVisibility());
            assertEquals(View.VISIBLE, diagnostics.getVisibility());
            assertSame("The actual diagnostic card stays in place through refresh",
                    firstCard, body.getChildAt(1));
            assertSame(oldHeadline, text(firstCard, "连接中断，正在重试"));

            selector.getChildAt(0).performClick();
            animator(logs, selector).end();
            assertEquals(0f, assertSynchronized(selector, timeline, diagnostics), .01f);
            assertSame(list, ReflectionHelpers.getField(logs, "list"));
            assertEquals(View.VISIBLE, timeline.getVisibility());
            assertEquals(View.INVISIBLE, diagnostics.getVisibility());
        } finally {
            scale.invoke(null, oldScale);
            Settings.Global.putFloat(activity.getContentResolver(),
                    Settings.Global.ANIMATOR_DURATION_SCALE, oldSetting);
            controller.pause().stop().destroy();
            ShadowChoreographer.setPaused(oldPaused);
            ShadowChoreographer.setFrameDelay(oldDelay);
        }
    }

    @Test public void disabledMotionSnapsAndKeepsFilterAndScrollPanes() {
        var controller = Robolectric.buildActivity(ReleaseActivity.class);
        var activity = controller.get();
        activity.getPreferences(0).edit().putInt("release_console_tab", 2).commit();
        float oldSetting = Settings.Global.getFloat(activity.getContentResolver(),
                Settings.Global.ANIMATOR_DURATION_SCALE, 1f);
        Settings.Global.putFloat(activity.getContentResolver(),
                Settings.Global.ANIMATOR_DURATION_SCALE, 0f);
        controller.create().start().resume().visible();
        try {
            var main = Shadows.shadowOf(Looper.getMainLooper());
            main.idleFor(Duration.ofMillis(100));
            ReleaseLogs logs = ReflectionHelpers.getField(activity, "logs");
            RadioGroup selector = ReflectionHelpers.getField(logs, "sectionSelector");
            FrameLayout deck = ReflectionHelpers.getField(logs, "sections");
            View timeline = deck.getChildAt(0);
            ScrollView diagnostics = (ScrollView) deck.getChildAt(1);
            LinearLayout filters = ReflectionHelpers.getField(logs, "filters");
            ListView list = ReflectionHelpers.getField(logs, "list");
            // The production logger collapses consecutive identical status transitions.
            for (int i = 0; i < 50; i++) ServiceEventLog.record(activity,
                    i % 2 == 0 ? "SESSION_CONNECTED" : "SESSION_BACKOFF");
            logs.refresh(ReleaseDashboardState.read(activity));
            filters.getChildAt(3).performClick();
            layout(activity);
            assertTrue(filters.getChildAt(3).isSelected());
            list.setSelectionFromTop(2, -5);
            layout(activity);
            // Keep the actual laid-out position, including a partially visible first row.
            int position = list.getFirstVisiblePosition();
            int top = list.getChildCount() == 0 ? 0 : list.getChildAt(0).getTop();
            assertTrue(list.getAdapter().getCount() > 5);
            assertTrue("Expected a scrolled or partially visible first row", position > 0 || top < 0);

            selector.getChildAt(1).performClick();
            assertEquals(1f, assertSynchronized(selector, timeline, diagnostics), .01f);
            assertEquals(View.INVISIBLE, timeline.getVisibility());
            assertEquals(View.VISIBLE, diagnostics.getVisibility());
            var body = (LinearLayout) diagnostics.getChildAt(0);
            // Expand the cards so this test exercises a real diagnostic scroll.
            for (int i = 3; i < body.getChildCount(); i += 2)
                ((LinearLayout) body.getChildAt(i)).getChildAt(0).performClick();
            layout(activity);
            diagnostics.scrollTo(0, 40);
            int diagnosticPosition = diagnostics.getScrollY();
            assertTrue("Expected a scrollable diagnostic pane", diagnosticPosition > 0);

            selector.getChildAt(0).performClick();
            assertEquals(0f, assertSynchronized(selector, timeline, diagnostics), .01f);
            assertSame(filters, ReflectionHelpers.getField(logs, "filters"));
            assertTrue(filters.getChildAt(3).isSelected());
            assertSame(list, ReflectionHelpers.getField(logs, "list"));
            assertEquals(position, list.getFirstVisiblePosition());
            if (list.getChildCount() > 0) assertEquals(top, list.getChildAt(0).getTop());

            selector.getChildAt(1).performClick();
            assertSame(diagnostics, deck.getChildAt(1));
            assertEquals(diagnosticPosition, diagnostics.getScrollY());
        } finally {
            Settings.Global.putFloat(activity.getContentResolver(),
                    Settings.Global.ANIMATOR_DURATION_SCALE, oldSetting);
            controller.pause().stop().destroy();
        }
    }

    @Test @Config(qualifiers = "w320dp-h568dp-night")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    public void narrowDiagnosticsShowsCompleteFieldsAndKeepsStableExpandedRows() {
        var controller = Robolectric.buildActivity(ReleaseActivity.class);
        var activity = controller.get();
        activity.getPreferences(0).edit().putInt("release_console_tab", 2).commit();
        var configuration = new android.content.res.Configuration(activity.getResources().getConfiguration());
        configuration.fontScale = 1.35f;
        activity.getResources().updateConfiguration(configuration, activity.getResources().getDisplayMetrics());
        float oldSetting = Settings.Global.getFloat(activity.getContentResolver(),
                Settings.Global.ANIMATOR_DURATION_SCALE, 1f);
        Settings.Global.putFloat(activity.getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 0f);
        controller.create().start().resume().visible();
        try {
            String exception = "synthetic.example.deep." + "VeryLongFailureClass".repeat(10);
            String target = "synthetic.example." + "longpackage".repeat(9);
            String summary = "已启用；合成诊断示例，多应用通知委托验证失败，保留所有实际状态和各阶段信息。";
            activity.getSharedPreferences(ReleaseServiceController.STATE, 0).edit()
                    .putBoolean("enabled", true).commit();
            activity.getSharedPreferences(CnSessionService.STATE, 0).edit()
                    .putString("phase", "BACKOFF").putBoolean("message_blocked", false).commit();
            activity.getSharedPreferences(NotificationPublisher.DIAGNOSTIC_STATE, 0).edit()
                    .putString("stage", "SYNTHETIC_PUBLISH")
                    .putString("notify_result", "SYNTHETIC_FAILURE")
                    .putString("exception_class", exception)
                    .putBoolean("delegate_query", true).putBoolean("target_channel_exists", false)
                    .putLong("updated_at", 123456789L).commit();
            activity.getSharedPreferences(CnNotificationReceipt.STATE, 0).edit()
                    .putString("notification_image_status", "合成大图状态")
                    .putString("notification_option_icon_status", "合成小图状态").commit();
            long retry = 123456789L;
            var item = new RootNotificationDelegation.ClientDiagnostic(target, "通知频道",
                    "VERIFY_FAILED", "VERIFY_DELEGATE", "SyntheticException", 7, 0L, retry);
            ReleaseDashboardState state = ReleaseDashboardState.read(activity);
            ReflectionHelpers.setField(state, "delegationDiagnostics", java.util.List.of(item));
            ReflectionHelpers.setField(state, "delegationSummary", summary);
            ReflectionHelpers.setField(state, "delegationStatus", "VERIFY_FAILED");
            ReflectionHelpers.setField(state, "delegationEnabled", true);
            ReleaseLogs logs = ReflectionHelpers.getField(activity, "logs");
            logs.refresh(state);
            RadioGroup selector = ReflectionHelpers.getField(logs, "sectionSelector");
            FrameLayout deck = ReflectionHelpers.getField(logs, "sections");
            ScrollView scroll = (ScrollView) deck.getChildAt(1);
            LinearLayout body = (LinearLayout) scroll.getChildAt(0);
            selector.getChildAt(1).performClick();
            layout(activity);
            var hero = (LinearLayout) body.getChildAt(1);
            var connection = text(hero, "连接中断，正在重试");
            assertNotNull(connection);
            assertEquals(new ReleaseUi(activity).WARNING, connection.getCurrentTextColor());
            assertFalse(hero.getChildAt(0).isClickable());
            for (String label : new String[]{"连接区域", "长连接时长", "上次心跳", "最近异常"})
                assertNotNull(text(hero, label));
            var delegateCard = (LinearLayout) body.getChildAt(7);
            assertNotNull(text(delegateCard, summary));
            var publishCard = (LinearLayout) body.getChildAt(5);
            assertNotNull(text(publishCard, "SYNTHETIC_FAILURE"));
            assertNotNull(text(publishCard, "SYNTHETIC_PUBLISH"));
            var longValue = text(publishCard, exception);
            assertNotNull(longValue);
            assertNull(longValue.getEllipsize());
            assertTrue(longValue.getMaxLines() > 1);
            assertEquals(LinearLayout.VERTICAL, ((LinearLayout) longValue.getParent()).getOrientation());
            assertTrue(longValue.getLineCount() > 1);
            assertTrue(longValue.getMeasuredWidth() <= ((View) longValue.getParent()).getMeasuredWidth());
            // Expand the remaining categories, including the structured delegation entry.
            for (int i : new int[]{3, 7, 9}) {
                var card = (LinearLayout) body.getChildAt(i);
                if ("已折叠".contentEquals(card.getChildAt(0).getStateDescription()))
                    card.getChildAt(0).performClick();
            }
            layout(activity);
            assertNotNull(text(delegateCard, target));
            for (String field : new String[]{"范围", "通知频道", "状态", "设置后的回读验证失败",
                    "阶段", "VERIFY_DELEGATE", "错误", "SyntheticException", "退出码", "7",
                    "计划重试", ReleaseUi.date(retry)}) assertNotNull(field, text(delegateCard, field));
            var imageCard = (LinearLayout) body.getChildAt(9);
            assertNotNull(text(imageCard, "合成大图状态"));
            assertNotNull(text(imageCard, "合成小图状态"));
            assertNotNull(text(imageCard, "图标模式"));
            assertNotNull(text(imageCard, "强调色"));
            assertNotNull(text(body.getChildAt(3), "接收时间"));
            assertNotNull(text(body.getChildAt(3), "近 24 小时通知"));
            scroll.scrollTo(0, 40);
            int position = scroll.getScrollY();
            assertTrue(position > 0);
            activity.getSharedPreferences(CnNotificationReceipt.STATE, 0).edit()
                    .putString("notification_image_status", "合成大图已更新").commit();
            logs.refresh(state);
            layout(activity);
            assertSame(hero, body.getChildAt(1));
            assertSame(delegateCard, body.getChildAt(7));
            assertSame(longValue, text(publishCard, exception));
            assertSame(imageCard, body.getChildAt(9));
            assertNotNull(text(imageCard, "合成大图已更新"));
            assertEquals(position, scroll.getScrollY());
            assertEquals("已展开", delegateCard.getChildAt(0).getStateDescription());
        } finally {
            Settings.Global.putFloat(activity.getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, oldSetting);
            controller.pause().stop().destroy();
        }
    }

    private static android.widget.TextView text(View root, String value) {
        if (root instanceof android.widget.TextView v && value.contentEquals(v.getText())) return v;
        if (root instanceof android.view.ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                var found = text(group.getChildAt(i), value);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static void layout(ReleaseActivity activity) {
        View root = activity.getWindow().getDecorView();
        ReleaseUi ui = new ReleaseUi(activity);
        int width = ui.dp(320), height = ui.dp(480);
        root.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, width, height);
    }

    private static ValueAnimator animator(ReleaseLogs logs, RadioGroup selector) {
        ReleaseUi ui = ReflectionHelpers.getField(logs, "ui");
        java.util.Map<?, ?> motions = ReflectionHelpers.getField(ui, "segmentMotions");
        ValueAnimator value = ReflectionHelpers.getField(motions.get(selector), "animator");
        assertNotNull("Expected running segment animator", value);
        return value;
    }

    private static float assertSynchronized(RadioGroup selector, View timeline, View diagnostics) {
        var pill = (ReleaseUi.SegmentPillDrawable)
                ((LayerDrawable) selector.getBackground()).getDrawable(1);
        float first = selector.getChildAt(0).getLeft();
        float last = selector.getChildAt(1).getLeft();
        assertNotEquals(first, last, .01f);
        float p = (pill.left() - first) / (last - first);
        float distance = Math.round(28 * selector.getResources().getDisplayMetrics().density)
                * (selector.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL ? -1f : 1f);
        assertEquals(1f - p, timeline.getAlpha(), .01f);
        assertEquals(p, diagnostics.getAlpha(), .01f);
        assertEquals(-distance * p, timeline.getTranslationX(), .5f);
        assertEquals(distance * (1f - p), diagnostics.getTranslationX(), .5f);
        return p;
    }
}
