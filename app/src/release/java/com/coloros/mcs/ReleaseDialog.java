package com.coloros.mcs;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Shared modal card, action row and input primitives for the Release console. */
final class ReleaseDialog {
    final Dialog dialog;
    final LinearLayout card;

    private final Activity activity;
    private final ReleaseUi ui;

    private ReleaseDialog(Activity activity, ReleaseUi ui, Dialog dialog, LinearLayout card) {
        this.activity = activity;
        this.ui = ui;
        this.dialog = dialog;
        this.card = card;
    }

    static ReleaseDialog create(Activity activity, ReleaseUi ui, String title,
            String description, boolean closable) {
        var card = ui.card();
        card.setPadding(ui.dp(22), ui.dp(22), ui.dp(22), ui.dp(20));
        var header = ui.horizontal();
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.addView(ui.sectionTitle(title), ui.weight(1));
        TextView close = null;
        if (closable) {
            close = ui.iconAction("×");
            close.setContentDescription("关闭 " + title);
            header.addView(close);
        }
        card.addView(header);
        if (description != null && !description.isEmpty()) {
            card.addView(ui.gap(10));
            var copy = ui.muted(description);
            copy.setLineSpacing(ui.dp(3), 1f);
            card.addView(copy);
        }
        card.addView(ui.gap(18));
        var dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(card);
        dialog.setCanceledOnTouchOutside(true);
        var window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            if (ReleaseUi.motionEnabled(activity))
                window.setWindowAnimations(R.style.ReleaseDialogAnimation);
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            window.setDimAmount(.58f);
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
        var surface = new ReleaseDialog(activity, ui, dialog, card);
        if (close != null) close.setOnClickListener(view -> dialog.dismiss());
        return surface;
    }

    static ReleaseDialog create(Activity activity, ReleaseUi ui, String title, String description) {
        return create(activity, ui, title, description, false);
    }

    void useTallAnimation() {
        var window = dialog.getWindow();
        if (window == null) return;
        if (ReleaseUi.motionEnabled(activity))
            window.setWindowAnimations(R.style.ReleaseTallDialogAnimation);
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                | WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN);
    }

    void present() {
        var window = dialog.getWindow();
        if (window != null) {
            int available = activity.getResources().getDisplayMetrics().widthPixels
                    - ui.dp(32);
            window.setLayout(Math.min(ui.dp(560), available),
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            window.setGravity(Gravity.CENTER);
        }
        dialog.show();
    }

    static LinearLayout actions(Activity activity, ReleaseUi ui, Button negative, Button positive) {
        var actions = ui.horizontal();
        actions.addView(negative, ui.weight(1));
        actions.addView(ui.gap(10));
        actions.addView(positive, ui.weight(1));
        return actions;
    }

    static LinearLayout option(Activity activity, ReleaseUi ui, String title, String description,
            boolean selected,
            View.OnClickListener listener) {
        View trailing = null;
        if (selected) {
            var mark = ui.text("✓", 18, ui.ACCENT, ui.medium);
            mark.setGravity(Gravity.CENTER);
            mark.setMinWidth(ui.dp(28));
            trailing = mark;
        }
        var row = ui.settingRow(title, description, trailing, false);
        row.setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(12));
        row.setBackground(ui.round(selected ? ui.ACCENT_SOFT : ui.SURFACE, ui.dp(16),
                selected ? ui.ACCENT : ui.STONE_EDGE, ui.dp(1)));
        row.setClickable(true);
        row.setFocusable(true);
        row.setContentDescription(title + (selected ? "，当前选中" : ""));
        row.setOnClickListener(listener);
        return row;
    }

    static EditText input(Activity activity, ReleaseUi ui, boolean multiline) {
        var input = new EditText(activity);
        input.setTextSize(14);
        input.setTextColor(ui.INK);
        input.setHintTextColor(ui.FAINT);
        input.setTypeface(multiline ? ui.mono : ui.regular);
        input.setBackground(ui.round(ui.SURFACE, ui.dp(16), ui.BORDER, ui.dp(1)));
        input.setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(12));
        input.setHighlightColor(ui.ACCENT_SOFT);
        input.setLineSpacing(ui.dp(3), 1f);
        if (multiline) {
            input.setSingleLine(false);
            input.setMinLines(5);
            input.setMaxLines(10);
            input.setVerticalScrollBarEnabled(true);
            input.setGravity(Gravity.TOP | Gravity.START);
        } else {
            input.setSingleLine(true);
            input.setMinHeight(ui.dp(52));
        }
        return input;
    }

    static TextView error(ReleaseUi ui) {
        var error = ui.muted("");
        error.setTextColor(ui.NEGATIVE);
        error.setVisibility(View.GONE);
        error.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        return error;
    }
}
