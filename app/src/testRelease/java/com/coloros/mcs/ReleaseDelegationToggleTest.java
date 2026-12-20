package com.coloros.mcs;

import static org.junit.Assert.*;
import android.app.Dialog;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.LinearLayout;
import com.google.android.material.materialswitch.MaterialSwitch;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowDialog;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 32)
@LooperMode(LooperMode.Mode.PAUSED)
public class ReleaseDelegationToggleTest {
    @Test public void delegationRequiresSwitchTouchAndConfirmationToDisable() {
        var controller = Robolectric.buildActivity(ReleaseActivity.class);
        var activity = controller.get();
        activity.getPreferences(0).edit().putInt("release_console_tab", 3).commit();
        var state = activity.getSharedPreferences(RootNotificationDelegation.STATE, 0);
        state.edit().clear().putBoolean("enabled", true)
                .putBoolean("revoke_pending", false)
                .putString("last_status", "CONFIGURED").commit();
        controller.create().start().resume().visible();
        try {
            var root = activity.getWindow().getDecorView();
            ReleaseSettingsLayoutTest.open(root, "高级设置");
            var toggle = (MaterialSwitch) view(root, "通知委托（Root），已开启，点按切换");
            var row = (LinearLayout) toggle.getParent();
            assertNotNull(text(row, "通知委托"));
            assertNotNull(text(row, "Root"));
            var card = (LinearLayout) row.getParent();
            assertNotNull(text(card, "重新配置"));
            assertNotNull(text(card, "Zygisk 目标应用"));
            assertFalse(row.isClickable());
            assertFalse(row.performClick());
            assertTrue(RootNotificationDelegation.enabled(activity));

            assertTrue(toggle.performClick());
            Dialog dialog = ShadowDialog.getLatestDialog();
            assertTrue(dialog.isShowing());
            assertEquals(R.style.ReleaseDialogAnimation,
                    dialog.getWindow().getAttributes().windowAnimations);
            var decor = dialog.getWindow().getDecorView();
            assertNotNull(text(decor, "关闭通知委托？"));
            assertTrue(RootNotificationDelegation.enabled(activity));
            text(decor, "取消").performClick();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertFalse(dialog.isShowing());
            assertTrue(RootNotificationDelegation.enabled(activity));
            assertEquals("通知委托（Root），已开启，点按切换",
                    documentSwitch(root).getContentDescription().toString());

            assertTrue(documentSwitch(root).performClick());
            dialog = ShadowDialog.getLatestDialog();
            text(dialog.getWindow().getDecorView(), "关闭").performClick();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertFalse(RootNotificationDelegation.enabled(activity));
            assertEquals("通知委托（Root），已关闭，点按切换",
                    documentSwitch(root).getContentDescription().toString());
            assertTrue(ServiceEventLog.read(activity).contains("UI_DELEGATION_DISABLED"));
        } finally {
            controller.pause().stop().destroy();
        }
    }

    private TextView text(View view, String label) {
        if (view instanceof TextView text && label.contentEquals(text.getText())) return text;
        if (view instanceof ViewGroup group) for (int i = 0; i < group.getChildCount(); i++) {
            var found = text(group.getChildAt(i), label);
            if (found != null) return found;
        }
        return null;
    }

    private MaterialSwitch documentSwitch(View view) {
        return (MaterialSwitch) this.view(view, "通知委托（Root），已关闭，点按切换",
                "通知委托（Root），已开启，点按切换");
    }

    private View view(View view, String... labels) {
        CharSequence description = view.getContentDescription();
        if (description != null) for (String label : labels)
            if (label.contentEquals(description)) return view;
        if (view instanceof ViewGroup group) for (int i = 0; i < group.getChildCount(); i++) {
            var found = this.view(group.getChildAt(i), labels);
            if (found != null) return found;
        }
        return null;
    }
}
