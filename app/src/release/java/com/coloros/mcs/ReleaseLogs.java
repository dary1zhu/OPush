package com.coloros.mcs;

import android.animation.ValueAnimator;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.ColorDrawable;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.inputmethod.InputMethodManager;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.IntConsumer;

final class ReleaseLogs {
    enum Page { HOME, SETTINGS, RAW }
    private static final String[] FILTERS = {"全部", "推送", "注册", "连接", "异常"};
    private final ReleaseActivity activity;
    private final ReleaseUi ui;
    private final Map<String, String> labels = new HashMap<>();
    private final Set<String> expanded = new LinkedHashSet<>(List.of("长连接"));
    private final List<ReleaseLogEvent> visible = new ArrayList<>();
    private List<ReleaseLogEvent> events = List.of();
    private String source;
    private boolean merged;
    private boolean pending;
    private List<?> diagnosticValues = List.of();
    private String query = "";
    private int filter;
    private boolean diagnostics;
    private int position;
    private int offset;
    private ReleaseLogEvent opened;
    private ListView list;
    private Timeline adapter;
    private LinearLayout host;
    private LinearLayout filters;
    private TextView empty;
    private View latest;
    private TextView raw;
    private Runnable cancelSearch;
    private ReleaseDashboardState state;
    Page page = Page.HOME;

    ReleaseLogs(ReleaseActivity activity, ReleaseUi ui) {
        this.activity = activity;
        this.ui = ui;
    }

    private int dp(int value) { return ui.dp(value); }

    private ImageView icon(int drawable, int size, String label) {
        ImageView view = new ImageView(activity);
        view.setImageResource(drawable);
        view.setColorFilter(label == null ? ui.MUTED : ui.INK);
        view.setScaleType(ImageView.ScaleType.FIT_CENTER);
        view.setContentDescription(label);
        view.setLayoutParams(new LinearLayout.LayoutParams(dp(size), dp(size)));
        return view;
    }

    private ImageView chevron() {
        var arrow = icon(R.drawable.ic_expand_more, 18, null);
        ((LinearLayout.LayoutParams) arrow.getLayoutParams()).setMarginStart(dp(7));
        return arrow;
    }

    private void enter(View view, int direction) {
        if (!ReleaseUi.motionEnabled(activity)) return;
        view.animate().cancel();
        view.setAlpha(.25f);
        view.setTranslationX(dp(14) * direction);
        view.animate().alpha(1f).translationX(0).setDuration(ReleaseUi.MOTION_TEXT_IN_MS)
                .setInterpolator(ReleaseUi.STANDARD_EASING).start();
    }

    private void transitionHeader(View incoming, View outgoing, int direction) {
        incoming.animate().cancel();
        outgoing.animate().cancel();
        incoming.setVisibility(View.VISIBLE);
        if (!ReleaseUi.motionEnabled(activity) || !incoming.isLaidOut()) {
            outgoing.setVisibility(View.INVISIBLE);
            incoming.setAlpha(1f);
            incoming.setTranslationX(0);
            return;
        }
        outgoing.animate().alpha(0f).translationX(-direction * dp(12))
                .setDuration(ReleaseUi.MOTION_TEXT_OUT_MS).setInterpolator(ReleaseUi.STANDARD_EASING)
                .withEndAction(() -> outgoing.setVisibility(View.INVISIBLE)).start();
        incoming.animate().alpha(1f).translationX(0)
                .setDuration(ReleaseUi.MOTION_CONTENT_MS).setInterpolator(ReleaseUi.STANDARD_EASING).start();
    }

    void header(LinearLayout header, View brand) {
        if (page != Page.HOME) return;
        var stack = new FrameLayout(activity);
        var title = ui.horizontal();
        var editor = ui.horizontal();
        header.removeView(brand);
        title.addView(brand);
        stack.addView(title, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER_VERTICAL));
        stack.addView(editor, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER_VERTICAL));
        header.addView(stack, ui.weight(1));
        editor.setVisibility(View.INVISIBLE);
        editor.setTranslationX(dp(12));
        editor.setAlpha(0f);
        var find = icon(R.drawable.ic_log_search, 42, "搜索");
        var menu = icon(R.drawable.ic_log_more, 42, "更多");
        for (var button : List.of(find, menu)) {
            button.setPadding(dp(10), dp(10), dp(10), dp(10));
            title.addView(button);
        }
        menu.setOnClickListener(view -> menu());
        var search = ReleaseDialog.input(activity, ui, false);
        search.setHint("搜索事件、应用或包名");
        search.setHintTextColor(ui.MUTED);
        search.setMinHeight(dp(44));
        search.setBackground(ui.round(ui.ACTIVE, dp(24), Color.TRANSPARENT, 0));
        editor.addView(search, ui.weight(1));
        var cancel = ui.textButton("取消");
        cancel.setTextColor(ui.INK);
        cancel.setMinWidth(dp(48));
        cancel.setMinimumWidth(dp(48));
        editor.addView(cancel);
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence text, int start, int count, int after) { }
            public void onTextChanged(CharSequence text, int start, int before, int count) { }
            public void afterTextChanged(Editable text) {
                query = text.toString().trim();
                if (list != null) applyFilters(true);
            }
        });
        find.setOnClickListener(view -> {
            if (cancelSearch != null) return;
            if (diagnostics) {
                ((ViewGroup) host.getChildAt(0)).getChildAt(0).performClick();
            }
            cancelSearch = () -> {
                search.setText("");
                search.clearFocus();
                search.setEnabled(false);
                activity.getSystemService(InputMethodManager.class)
                        .hideSoftInputFromWindow(search.getWindowToken(), 0);
                transitionHeader(title, editor, -1);
            };
            transitionHeader(editor, title, 1);
            search.setEnabled(true);
            search.requestFocus();
            activity.getSystemService(InputMethodManager.class).showSoftInput(search, 0);
        });
        cancel.setOnClickListener(view -> closeSearch());
    }

    boolean closeSearch() {
        if (cancelSearch == null) return false;
        var dismiss = cancelSearch;
        cancelSearch = null;
        dismiss.run();
        return true;
    }

    void detach() {
        if (list != null) {
            position = list.getFirstVisiblePosition();
            offset = list.getChildCount() == 0 ? 0 : list.getChildAt(0).getTop();
        }
        closeSearch();
        host = null;
        list = null;
        raw = null;
        adapter = null;
        filters = null;
        latest = null;
        empty = null;
    }

    private void menu() {
        choose("更多", List.of("日志记录设置", "查看原始日志", "导出日志（TXT）", "导出诊断包", "清空日志"),
                -1, choice -> {
                    switch (choice) {
                        case 0 -> activity.openLogPage(Page.SETTINGS);
                        case 1 -> activity.openLogPage(Page.RAW);
                        case 2 -> activity.requestLogExport(true);
                        case 3 -> activity.requestLogExport(false);
                        case 4 -> confirmClear();
                    }
                }, R.drawable.ic_log_settings, R.drawable.ic_log_raw, R.drawable.ic_log_download,
                R.drawable.ic_log_download, R.drawable.ic_log_trash);
    }

    private void choose(String title, List<String> options, int selected, IntConsumer action, int... icons) {
        var dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        var scroll = new ScrollView(activity);
        boolean menu = icons.length > 0;
        var content = menu ? ui.vertical() : ui.card();
        if (menu) {
            var background = ui.round(ui.STONE_MID, dp(26), Color.TRANSPARENT, 0);
            float radius = dp(26);
            background.setCornerRadii(new float[]{radius, radius, radius, radius, 0, 0, 0, 0});
            content.setBackground(background);
            content.setPadding(dp(23), dp(10), dp(23), dp(26));
            var handle = new View(activity);
            handle.setBackground(ui.pill(ui.FAINT));
            var params = new LinearLayout.LayoutParams(dp(38), dp(4));
            params.gravity = Gravity.CENTER_HORIZONTAL;
            params.bottomMargin = dp(15);
            content.addView(handle, params);
        } else content.setPadding(dp(22), dp(12), dp(22), dp(22));
        if (selected >= 0) content.addView(ui.sectionTitle(title));
        for (int index = 0; index < options.size(); index++) {
            int choice = index;
            String name = options.get(index);
            var row = ui.horizontal();
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(dp(50));
            int color = menu && icons[index] == R.drawable.ic_log_trash
                    ? activity.getColor(R.color.opush_log_clear) : ui.INK;
            var label = ui.text(name, 15, color, menu ? ui.regular : ui.medium);
            if (menu) {
                if (index > 0) {
                    var divider = new View(activity);
                    divider.setBackgroundColor(ui.STONE_EDGE);
                    content.addView(divider, new LinearLayout.LayoutParams(-1, dp(1)));
                }
                var drawable = activity.getDrawable(icons[index]).mutate();
                drawable.setTint(color);
                label.setCompoundDrawablesRelativeWithIntrinsicBounds(drawable, null, null, null);
                label.setCompoundDrawablePadding(dp(15));
                label.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            }
            row.addView(label, ui.weight(1));
            if (index == selected) row.addView(ui.text("✓", 18, ui.POSITIVE, ui.bold));
            row.setOnClickListener(view -> {
                dialog.dismiss();
                action.accept(choice);
            });
            content.addView(row, ui.matchWrap());
        }
        scroll.addView(content);
        dialog.setContentView(scroll);
        dialog.setCanceledOnTouchOutside(true);
        var window = dialog.getWindow();
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.setGravity(Gravity.BOTTOM);
        window.setLayout(-1, -2);
        if (menu) {
            window.setWindowAnimations(ReleaseUi.motionEnabled(activity)
                    ? R.style.ReleaseLogMenuAnimation : 0);
        }
        dialog.show();
    }

    private void confirmClear() {
        var surface = ReleaseDialog.create(activity, ui, "清空全部日志？", null);
        var cancel = ui.button("取消", false);
        var clear = ui.button("清空日志", true);
        cancel.setOnClickListener(view -> surface.dialog.dismiss());
        clear.setOnClickListener(view -> {
            ServiceEventLog.clear(activity);
            surface.dialog.dismiss();
            opened = null;
            if (list != null) {
                updateEvents();
                applyFilters(true);
            } else refresh(state);
        });
        surface.card.addView(ReleaseDialog.actions(activity, ui, cancel, clear));
        surface.present();
    }

    void render(LinearLayout content, ReleaseDashboardState dashboard) {
        host = content;
        state = dashboard;
        content.removeAllViews();
        raw = null;
        list = null;
        boolean home = page == Page.HOME;
        content.setPadding(dp(20), dp(6), dp(20), dp(home ? 82 : 20));
        if (page == Page.SETTINGS) {
            settings(content);
            return;
        }
        if (page == Page.RAW) {
            raw = ui.text(ServiceEventLog.read(activity), 12, ui.INK, ui.mono);
            raw.setHint("暂无运行日志");
            raw.setTextIsSelectable(true);
            raw.setLineSpacing(dp(5), 1f);
            var card = ui.card();
            card.addView(raw, ui.matchWrap());
            content.addView(card, ui.matchWrap());
            return;
        }
        content.addView(ui.segmentSelector(new String[]{"运行日志", "诊断信息"}, diagnostics ? 1 : 0,
                index -> {
                    if (diagnostics == (index == 1)) return;
                    closeSearch();
                    diagnostics = index == 1;
                    content.removeViews(1, content.getChildCount() - 1);
                    showSection(content);
                    for (int child = 1; child < content.getChildCount(); child++)
                        enter(content.getChildAt(child), diagnostics ? 1 : -1);
                }), ui.matchWrap());
        showSection(content);
    }

    private void showSection(LinearLayout content) {
        list = null;
        if (diagnostics) {
            showDiagnostics(content);
            return;
        }
        filters = ui.horizontal();
        for (int index = 0; index < FILTERS.length; index++) {
            int choice = index;
            var chip = ui.segmentedButton(FILTERS[index], index == filter);
            chip.setMinHeight(dp(36));
            chip.setPadding(0, 0, 0, 0);
            chip.setTextSize(13);
            chip.setOnClickListener(view -> {
                if (filter == choice) return;
                int direction = Integer.compare(choice, filter);
                filter = choice;
                applyFilters(true);
                enter(visible.isEmpty() ? empty : list, direction);
            });
            var params = ui.weight(1);
            if (index > 0) params.leftMargin = dp(6);
            filters.addView(chip, params);
        }
        content.addView(ui.gap(14));
        content.addView(filters, ui.matchWrap());
        content.addView(ui.gap(14));
        var frame = new FrameLayout(activity);
        frame.setBackground(ui.round(Color.TRANSPARENT, dp(22), Color.TRANSPARENT, 0));
        frame.setClipToOutline(true);
        list = new ListView(activity);
        list.setDivider(null);
        list.setVerticalScrollBarEnabled(false);
        list.setSelector(new ColorDrawable(Color.TRANSPARENT));
        adapter = new Timeline();
        list.setAdapter(adapter);
        frame.addView(list, new FrameLayout.LayoutParams(-1, -1));
        empty = ui.muted("");
        empty.setGravity(Gravity.CENTER);
        frame.addView(empty, new FrameLayout.LayoutParams(-1, -1));
        latest = ui.iconAction("↑");
        latest.setContentDescription("返回最新");
        latest.setBackground(ui.pill(ui.ACTIVE));
        latest.setElevation(dp(3));
        latest.setVisibility(View.GONE);
        latest.setOnClickListener(view -> {
            opened = null;
            applyFilters(true);
        });
        var corner = new FrameLayout.LayoutParams(dp(44), dp(44), Gravity.BOTTOM | Gravity.END);
        corner.setMargins(0, 0, dp(12), dp(12));
        frame.addView(latest, corner);
        list.setOnScrollListener(new android.widget.AbsListView.OnScrollListener() {
            public void onScrollStateChanged(android.widget.AbsListView view, int mode) { }
            public void onScroll(android.widget.AbsListView view, int first, int count, int total) {
                if (view != list || count == 0) return;
                latest.setVisibility(first > 0 || pending ? View.VISIBLE : View.GONE);
            }
        });
        var surface = new ReleaseStoneLayout(activity, ui.density);
        surface.addView(frame, new LinearLayout.LayoutParams(-1, -1));
        content.addView(surface, new LinearLayout.LayoutParams(-1, 0, 1));
        updateEvents();
        applyFilters(false);
        if (position > 0) list.setSelectionFromTop(position, offset);
        position = 0;
    }

    private String label(String name) {
        if (name.isEmpty()) return "";
        return labels.computeIfAbsent(name, key -> {
            try {
                var manager = activity.getPackageManager();
                return manager.getApplicationLabel(manager.getApplicationInfo(key, 0)).toString();
            } catch (android.content.pm.PackageManager.NameNotFoundException ignored) {
                return key;
            }
        });
    }

    private boolean updateEvents() {
        String lines = ServiceEventLog.storedLines(activity);
        boolean merge = ServiceEventLog.mergeHeartbeats(activity);
        if (lines.equals(source) && merged == merge) return false;
        source = lines;
        merged = merge;
        events = ReleaseLogEvent.parse(ServiceEventLog.read(activity), merge);
        if (list == null || list.getChildCount() == 0) opened = null;
        return true;
    }

    boolean attached() { return host != null; }

    void refresh(ReleaseDashboardState dashboard) {
        state = dashboard;
        if (raw != null && !raw.hasSelection() && !raw.isPressed()) {
            String text = ServiceEventLog.read(activity);
            if (!text.contentEquals(raw.getText())) raw.setText(text);
        }
        if (page == Page.HOME && diagnostics) {
            showDiagnostics(host);
        } else if (list != null && updateEvents()) {
            if (list.canScrollVertically(-1) || opened != null) {
                pending = true;
                latest.setVisibility(View.VISIBLE);
            } else applyFilters(false);
        }
    }

    private void applyFilters(boolean reset) {
        if (reset) opened = null;
        pending = false;
        for (int index = 0; index < filters.getChildCount(); index++) {
            var chip = (TextView) filters.getChildAt(index);
            boolean active = index == filter;
            ui.applySegmentedSelection(chip, active);
            chip.setContentDescription(FILTERS[index] + (active ? "，当前筛选" : ""));
        }
        visible.clear();
        for (var event : events) {
            if (event.matches(filter, query, query.isEmpty() ? "" : label(event.app())))
                visible.add(event);
        }
        empty.setText(events.isEmpty() ? "暂无运行日志" : "没有匹配的日志");
        empty.setVisibility(visible.isEmpty() ? View.VISIBLE : View.GONE);
        latest.setVisibility(View.GONE);
        adapter.notifyDataSetChanged();
        if (reset) list.setSelection(0);
    }

    private void copy(ReleaseLogEvent event) {
        activity.getSystemService(ClipboardManager.class)
                .setPrimaryClip(ClipData.newPlainText("日志", event.raw()));
        if (android.os.Build.VERSION.SDK_INT < 33)
            Toast.makeText(activity, "已复制", Toast.LENGTH_SHORT).show();
    }

    private final class Timeline extends BaseAdapter {
        public int getCount() { return visible.size(); }
        public ReleaseLogEvent getItem(int index) { return visible.get(index); }
        public long getItemId(int index) { return index; }

        public View getView(int index, View reused, ViewGroup parent) {
            var row = reused == null ? new EventRow() : (EventRow) reused;
            var event = getItem(index);
            row.bind(event, index > 0, index + 1 < getCount());
            return row;
        }
    }

    private final class Disclosure extends LinearLayout {
        private final ImageView arrow;
        private float fraction;
        private ValueAnimator animator;

        Disclosure(ImageView arrow) {
            super(activity);
            this.arrow = arrow;
            setOrientation(VERTICAL);
        }

        void expand(boolean open, boolean animate) {
            if (animator != null) animator.cancel();
            float target = open ? 1f : 0f;
            if (!animate || !ReleaseUi.motionEnabled(activity) || fraction == target) {
                apply(target);
                return;
            }
            animator = ValueAnimator.ofFloat(fraction, target);
            animator.setDuration(ReleaseUi.MOTION_TEXT_IN_MS);
            animator.setInterpolator(ReleaseUi.STANDARD_EASING);
            animator.addUpdateListener(value -> apply((float) value.getAnimatedValue()));
            animator.start();
        }

        private void apply(float progress) {
            fraction = progress;
            arrow.setRotation(180f * progress);
            setAlpha(progress);
            setVisibility(progress == 0 ? GONE : VISIBLE);
            requestLayout();
        }

        @Override protected void onMeasure(int widthSpec, int heightSpec) {
            super.onMeasure(widthSpec, heightSpec);
            setMeasuredDimension(getMeasuredWidth(), Math.round(getMeasuredHeight() * fraction));
        }
    }

    private final class EventRow extends LinearLayout {
        private final TextView time = ui.text("", 11, ui.MUTED, ui.mono);
        private final TextView title = ui.text("", 14, ui.INK, ui.medium);
        private final TextView owner = ui.text("", 12, ui.MUTED, ui.regular);
        private final View dot = new View(activity);
        private final ImageView arrow = chevron();
        private final Disclosure fields = new Disclosure(arrow);
        private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
        private ReleaseLogEvent bound;
        private boolean above;
        private boolean below;
        private final LinearLayout line = ui.horizontal();

        EventRow() {
            super(activity);
            setOrientation(VERTICAL);
            setPadding(dp(12), 0, dp(12), 0);
            track.setColor(ui.MUTED);
            track.setAlpha(108);
            track.setStrokeWidth(getResources().getDisplayMetrics().density);
            line.setBaselineAligned(false);
            line.setGravity(Gravity.CENTER_VERTICAL);
            line.setMinimumHeight(dp(51));
            time.setSingleLine();
            line.addView(time);
            var marker = new LinearLayout.LayoutParams(dp(7), dp(7));
            marker.setMargins(dp(9), 0, dp(12), 0);
            line.addView(dot, marker);
            title.setMaxLines(2);
            title.setEllipsize(android.text.TextUtils.TruncateAt.END);
            line.addView(title, ui.weight(1));
            owner.setSingleLine();
            owner.setMaxWidth(dp(76));
            owner.setEllipsize(android.text.TextUtils.TruncateAt.END);
            owner.setPadding(dp(6), 0, 0, 0);
            line.addView(owner);
            line.addView(arrow);
            addView(line, ui.matchWrap());
            var params = ui.matchWrap();
            params.leftMargin = dp(88);
            addView(fields, params);
        }

        @Override protected void dispatchDraw(Canvas canvas) {
            float center = line.getLeft() + (dot.getLeft() + dot.getRight()) / 2f;
            if (above) canvas.drawLine(center, 0, center, line.getTop() + dot.getTop(), track);
            if (below) canvas.drawLine(center, line.getTop() + dot.getBottom(), center, getHeight(), track);
            super.dispatchDraw(canvas);
        }

        void bind(ReleaseLogEvent event, boolean previous, boolean continues) {
            above = previous;
            below = continues;
            invalidate();
            if (bound == event) {
                disclose(opened == event, false);
                return;
            }
            bound = event;
            time.setText(event.time());
            title.setText(event.title());
            title.setTextColor(event.failed() ? ui.NEGATIVE : ui.INK);
            owner.setText(event.count() > 1 ? "× " + event.count() : label(event.app()));
            dot.setBackground(ui.pill(event.failed() ? ui.NEGATIVE : event.heartbeat() ? ui.MUTED
                    : event.success() ? ui.POSITIVE : ui.ACCENT));
            line.setOnClickListener(view -> {
                opened = opened == event ? null : event;
                for (int index = 0; index < list.getChildCount(); index++) {
                    var row = (EventRow) list.getChildAt(index);
                    row.disclose(row.bound == opened, true);
                }
            });
            line.setOnLongClickListener(view -> { copy(event); return true; });
            fields.removeAllViews();
            disclose(opened == event, false);
        }

        void disclose(boolean open, boolean animate) {
            fields.expand(open, animate);
            if (!open || fields.getChildCount() > 0) return;
            var event = bound;
            fields.setBackground(ui.round(ui.STONE_SUNK, dp(14), Color.TRANSPARENT, 0));
            fields.setPadding(dp(12), dp(8), dp(12), dp(4));
            var detail = ui.mono(event.raw());
            detail.setMaxLines(12);
            detail.setEllipsize(android.text.TextUtils.TruncateAt.END);
            fields.addView(detail, ui.matchWrap());
            var button = ui.textButton("复制日志");
            button.setOnClickListener(view -> copy(event));
            fields.addView(button);
        }
    }

    private void settings(LinearLayout content) {
        var card = ui.card();
        var limit = ui.keyValue("保留条数", String.valueOf(ServiceEventLog.limit(activity)));
        limit.setMinimumHeight(dp(42));
        limit.setOnClickListener(view -> {
            var values = List.of("100", "500", "1000", "5000");
            choose("保留条数", values, values.indexOf(String.valueOf(ServiceEventLog.limit(activity))), index -> {
                ServiceEventLog.setLimit(activity, Integer.parseInt(values.get(index)));
                content.removeAllViews();
                settings(content);
            });
        });
        card.addView(limit, ui.matchWrap());
        card.addView(ui.switchSettingRow("记录心跳日志", null, ServiceEventLog.heartbeatEnabled(activity),
                true, (button, checked) -> ServiceEventLog.setHeartbeatEnabled(activity, checked)));
        card.addView(ui.switchSettingRow("合并重复心跳", null, ServiceEventLog.mergeHeartbeats(activity),
                true, (button, checked) -> ServiceEventLog.setMergeHeartbeats(activity, checked)));
        content.addView(card, ui.matchWrap());
        content.addView(ui.gap(14));
        var sensitive = ui.card();
        activity.populateLogOptions(sensitive);
        content.addView(sensitive, ui.matchWrap());
    }

    private void showDiagnostics(LinearLayout content) {
        var receipt = activity.getSharedPreferences(CnNotificationReceipt.STATE, 0);
        String image = receipt.getString("notification_image_status", "未尝试");
        String small = receipt.getString("notification_option_icon_status", "未尝试");
        String mode = NotificationIconCatalog.mode(activity).label;
        boolean color = NotificationIconCatalog.colorizeEnabled(activity);
        var values = List.of(state.connectionHeadline(), state.connectionDuration(), state.region.code,
                state.recentNotifications, state.diagnostic, state.delegationSummary, state.delegationDiagnostics,
                state.delegationEnabled, state.delegationStatus, image, small, mode, color);
        if (!updateEvents() && values.equals(diagnosticValues) && content.getChildCount() > 1) return;
        diagnosticValues = values;
        content.removeViews(1, content.getChildCount() - 1);
        String heartbeat = "—";
        String disconnect = "—";
        String received = "—";
        String receivedAt = "—";
        for (var event : events) {
            if (event.heartbeat() && heartbeat.equals("—")) heartbeat = event.date() + " " + event.time();
            if (event.code().equals("PUSH_RECEIVED") && receivedAt.equals("—")) {
                received = event.app().isEmpty() ? "—" : label(event.app());
                receivedAt = event.date() + " " + event.time();
            }
            if (disconnect.equals("—") && event.code().startsWith("SESSION_") && event.failed())
                disconnect = event.title();
        }
        block(content, "长连接", state.connectionHeadline(), false,
                "连接区域", state.region.code, "长连接时长", state.connectionDuration(),
                "上次心跳", heartbeat, "最近异常", disconnect);
        block(content, "推送接收", received, false, "接收时间", receivedAt,
                "近 24 小时通知", Integer.toString(state.recentNotifications));
        var publish = state.diagnostic;
        block(content, "通知发布", publish.result().equals("none") ? "—" : publish.result(),
                !publish.exceptionClass().equals("none"),
                "阶段", publish.stage(), "委托查询", publish.delegateQuery() ? "是" : "否",
                "目标频道", publish.targetChannelExists() ? "存在" : "不存在",
                "更新时间", ReleaseUi.date(publish.updatedAt()), "异常类", publish.exceptionClass());
        var clients = new ArrayList<String>();
        for (var item : state.delegationDiagnostics) {
            clients.add(item.target());
            clients.add(item.description());
        }
        if (clients.isEmpty()) {
            clients.add("通知委托");
            clients.add(state.delegationEnabled ? "已开启" : "已关闭");
        }
        block(content, "通知委托", state.delegationSummary, state.delegationStatus.contains("FAIL"),
                clients.toArray(new String[0]));
        block(content, "通知图片", image, false, "大图状态", image, "小图状态", small,
                "图标模式", mode, "强调色", color ? "开启" : "关闭");
    }

    private final Set<String> seen = new LinkedHashSet<>();

    private void block(LinearLayout content, String title, String summary, boolean problem, String... pairs) {
        if (seen.add(title) && problem) expanded.add(title);
        var card = ui.card();
        card.setPadding(dp(16), dp(4), dp(16), dp(4));
        var heading = ui.horizontal();
        heading.setBaselineAligned(false);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        heading.setMinimumHeight(dp(52));
        heading.addView(ui.text(title, 16, ui.INK, ui.bold));
        var value = ui.text(summary, 13, problem ? ui.NEGATIVE : ui.MUTED, ui.regular);
        value.setGravity(Gravity.END);
        value.setMaxLines(2);
        value.setEllipsize(android.text.TextUtils.TruncateAt.END);
        value.setPadding(dp(8), 0, 0, 0);
        heading.addView(value, ui.weight(1));
        var arrow = chevron();
        heading.addView(arrow);
        card.addView(heading);
        var details = new Disclosure(arrow);
        for (int index = 0; index < pairs.length; index += 2) {
            if (pairs[index].equals("异常类") && pairs[index + 1].equals("none")) continue;
            details.addView(ui.keyValue(pairs[index], pairs[index + 1]));
            details.addView(ui.gap(14));
        }
        card.addView(details);
        details.expand(expanded.contains(title), false);
        heading.setOnClickListener(view -> {
            boolean open = expanded.add(title);
            if (!open) expanded.remove(title);
            details.expand(open, true);
        });
        content.addView(ui.gap(14));
        content.addView(card, ui.matchWrap());
    }
}
