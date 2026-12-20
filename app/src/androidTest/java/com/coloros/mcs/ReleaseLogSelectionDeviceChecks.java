package com.coloros.mcs;

import android.app.Instrumentation;
import android.content.Intent;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.Selection;
import android.text.Spannable;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

/** Reports selection state only; log contents never leave the device. */
final class ReleaseLogSelectionDeviceChecks {
    static void run(Instrumentation test, Bundle out) throws Exception {
        var preferences = test.getTargetContext().getSharedPreferences("ReleaseActivity", 0);
        int originalTab = preferences.getInt("release_console_tab", 0);
        preferences.edit().putInt("release_console_tab", 2).commit();
        var activity = (ReleaseActivity) test.startActivitySync(new Intent(test.getTargetContext(),
                ReleaseActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        preferences.edit().putInt("release_console_tab", originalTab).commit();
        test.runOnMainSync(() -> activity.openLogPage(ReleaseLogs.Page.RAW));
        test.waitForIdleSync();
        TextView[] logs = new TextView[1];
        Rect visible = new Rect();
        test.runOnMainSync(() -> {
            logs[0] = find(activity.getWindow().getDecorView());
            if (logs[0] == null) throw new IllegalStateException("OPEN_LOG_TAB_FIRST");
            logs[0].requestFocus();
        });
        test.waitForIdleSync();
        test.runOnMainSync(() -> {
            logs[0] = find(activity.getWindow().getDecorView());
            logs[0].getGlobalVisibleRect(visible);
            out.putBoolean("selectable", logs[0].isTextSelectable());
            out.putBoolean("long_clickable", logs[0].isLongClickable());
        });
        long down = SystemClock.uptimeMillis();
        float x = visible.left + 60, y = visible.top + 25;
        var press = MotionEvent.obtain(down, down, MotionEvent.ACTION_DOWN, x, y, 0);
        test.sendPointerSync(press);
        press.recycle();
        SystemClock.sleep(1000);
        var release = MotionEvent.obtain(down, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, x, y, 0);
        test.sendPointerSync(release);
        release.recycle();
        test.waitForIdleSync();
        int[] range = new int[2];
        test.runOnMainSync(() -> {
            logs[0] = find(activity.getWindow().getDecorView());
            out.putBoolean("touch_selected", logs[0].hasSelection());
            range[0] = logs[0].getSelectionStart();
            range[1] = logs[0].getSelectionEnd();
        });
        if (!out.getBoolean("touch_selected")) throw new IllegalStateException("LONG_PRESS_NO_SELECTION");
        SystemClock.sleep(5000);
        test.runOnMainSync(() -> {
            var current = find(activity.getWindow().getDecorView());
            if (current != logs[0] || current.getSelectionStart() != range[0]
                    || current.getSelectionEnd() != range[1])
                throw new IllegalStateException("SELECTION_LOST");
            out.putBoolean("selection_survived_refresh", true);
            out.putInt("selected_length", range[1] - range[0]);
            Selection.removeSelection((Spannable) current.getText());
        });
    }

    private static TextView find(View view) {
        if (view instanceof TextView text && text.isTextSelectable()) return text;
        if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                var found = find(group.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }
}
