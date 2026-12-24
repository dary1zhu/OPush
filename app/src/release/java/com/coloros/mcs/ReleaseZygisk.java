package com.coloros.mcs;

import android.app.Activity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ExecutorService;

/** Zygisk targeting: the per-client switch, its status cache and the target editor. */
final class ReleaseZygisk {
    private final ExecutorService worker;
    private final ZygiskTargetManager.RootRunner moduleRoot;
    private final Map<String, ZygiskTargetManager.Status> statuses = new HashMap<>();
    private final Set<String> busy = new HashSet<>();

    ReleaseZygisk(ExecutorService worker, ZygiskTargetManager.RootRunner moduleRoot) {
        this.worker = worker;
        this.moduleRoot = moduleRoot;
    }

    void forget(String pkg) {
        statuses.remove(pkg);
    }

    void addSwitch(LinearLayout card, ReleaseUi ui, Activity activity, String pkg,
            Runnable onStatusChanged) {
        ZygiskTargetManager.Status status = statuses.get(pkg);
        boolean pending = busy.contains(pkg);
        if (status == null && !pending) refresh(activity, pkg, onStatusChanged);
        String availability = pending ? "正在读取或更新 Zygisk 模块配置…"
                : status == null
                ? "需要安装 OPlus Region Zygisk 并授权 Root，当前不可配置。"
                : !status.available() ? (status.detail().isEmpty()
                ? "Zygisk 模块不可用，当前不可配置。" : status.detail())
                : !status.masterEnabled() ? status.detail()
                : "按应用开启 OPlus 属性伪装；重启目标应用进程后生效。";
        boolean checked = status != null && status.selected();
        String description = status == null || status.model() == null ? null : "伪装为 " + status.model().label;
        if (pending || status == null || !status.available() || !status.masterEnabled()) {
            if (description == null) description = availability;
            else description += "\n" + availability;
        }
        card.addView(ui.clientSwitch(R.drawable.ic_client_cube, "Zygisk 伪装", description, checked,
                status != null && status.available() && !pending, Integer.MAX_VALUE,
                (button, enabled) -> update(activity, pkg, enabled, onStatusChanged)));
    }

    private void refresh(Activity activity, String pkg, Runnable onStatusChanged) {
        if (!busy.add(pkg)) return;
        worker.execute(() -> {
            ZygiskTargetManager.Status status;
            try {
                status = ZygiskTargetManager.status(pkg);
                ZygiskTargetManager.remember(activity, "CONFIG_READ_OK", "Zygisk 模块配置可读");
            } catch (ZygiskTargetManager.Failure failure) {
                ZygiskTargetManager.rememberFailure(activity, failure);
                ServiceEventLog.recordDiagnostic(activity, "UI_ZYGISK_STATUS_FAILED", pkg,
                        "READ_CONFIG", failure.code(), "IOException");
                status = new ZygiskTargetManager.Status(false, false, false,
                        failure.userMessage());
            } catch (Exception unavailable) {
                status = new ZygiskTargetManager.Status(false, false, false,
                        "读取 Zygisk 模块配置失败");
            }
            ZygiskTargetManager.Status resolved = status;
            activity.runOnUiThread(() -> {
                if (activity.isFinishing() || activity.isDestroyed()) return;
                busy.remove(pkg);
                statuses.put(pkg, resolved);
                onStatusChanged.run();
            });
        });
    }

    private void update(Activity activity, String pkg, boolean enabled, Runnable onStatusChanged) {
        if (!busy.add(pkg)) return;
        onStatusChanged.run();
        worker.execute(() -> {
            ZygiskTargetManager.Status status = null;
            ZygiskTargetManager.Failure failure = null;
            try {
                status = ZygiskTargetManager.setPackageEnabled(pkg, enabled);
                ZygiskTargetManager.remember(activity, "RULE_SAVED", "Zygisk 应用规则已保存");
            } catch (ZygiskTargetManager.Failure rejected) {
                failure = rejected;
                ZygiskTargetManager.rememberFailure(activity, rejected);
                ServiceEventLog.recordDiagnostic(activity, "UI_ZYGISK_CONFIG_FAILED", pkg,
                        "WRITE_RULE", rejected.code(), "IOException");
            } catch (Exception unavailable) {
                failure = new ZygiskTargetManager.Failure("ROOT_COMMAND_FAILED",
                        "Root 命令执行失败");
                ZygiskTargetManager.rememberFailure(activity, failure);
                ServiceEventLog.recordDiagnostic(activity, "UI_ZYGISK_CONFIG_FAILED", pkg,
                        "WRITE_RULE", failure.code(), "IOException");
            }
            ZygiskTargetManager.Status resolved = status;
            ZygiskTargetManager.Failure rejected = failure;
            activity.runOnUiThread(() -> {
                if (activity.isFinishing() || activity.isDestroyed()) return;
                busy.remove(pkg);
                if (resolved != null) statuses.put(pkg, resolved);
                Toast.makeText(activity, resolved != null ? "规则已保存；重启目标应用进程后生效"
                        : "Zygisk 配置失败：" + (rejected == null
                        ? "Root 或 Zygisk 模块不可用" : rejected.userMessage())
                        + "，原有规则保持不变", Toast.LENGTH_SHORT).show();
                onStatusChanged.run();
            });
        });
    }

    void showEditor(Activity activity, ReleaseUi ui, Runnable onSaved, Runnable onUnavailable) {
        var search = ReleaseDialog.input(activity, ui, false);
        search.setHint("搜索应用名称或包名");
        search.setInputType(android.text.InputType.TYPE_CLASS_TEXT);
        search.setEnabled(false);
        var countLabel = ui.text("正在读取…", 13, ui.MUTED, ui.medium);
        var list = ui.vertical();
        var listScroll = new android.widget.ScrollView(activity);
        listScroll.setFillViewport(false);
        listScroll.setVerticalScrollBarEnabled(true);
        listScroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        listScroll.setBackground(ui.round(ui.STONE_SUNK, ui.dp(16), android.graphics.Color.TRANSPARENT, 0));
        listScroll.setPadding(ui.dp(6), ui.dp(4), ui.dp(6), ui.dp(4));
        list.addView(ui.emptyState("加载应用列表…"), ui.matchWrap());
        listScroll.addView(list, new android.widget.ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        float fontScale = activity.getResources().getConfiguration().fontScale;
        int availableHeight = activity.getResources().getDisplayMetrics().heightPixels
                - ui.dp(400 + 120 * Math.max(0f, fontScale - 1f));
        listScroll.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                Math.max(ui.dp(100), Math.min(ui.dp(420), availableHeight))));

        var body = ui.vertical();
        body.addView(search, ui.matchWrap());
        body.addView(ui.gap(10));
        body.addView(countLabel, ui.matchWrap());
        body.addView(ui.gap(8));
        body.addView(listScroll);
        var error = ReleaseDialog.error(ui);
        body.addView(ui.gap(6));
        body.addView(error, ui.matchWrap());

        var selected = new LinkedHashSet<String>();
        var apps = new ArrayList<ZygiskTargetManager.TargetApp>();
        var loaded = new boolean[]{false};
        Runnable refreshList = () -> renderApps(ui, list, search.getText().toString(),
                apps, selected, countLabel);
        search.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence text, int start, int before, int count) {
                refreshList.run();
            }
            @Override public void afterTextChanged(android.text.Editable text) {}
        });
        var surface = ReleaseDialog.create(activity, ui, "Zygisk 目标应用", null, true);
        surface.card.addView(body, ui.matchWrap());
        surface.card.addView(ui.gap(18));
        var cancel = ui.button("取消", false);
        cancel.setOnClickListener(view -> surface.dialog.dismiss());
        var confirm = ui.button("保存", true);
        confirm.setEnabled(false);
        surface.card.addView(ReleaseDialog.actions(activity, ui, cancel, confirm), ui.matchWrap());
        surface.useTallAnimation();
        surface.present();

        worker.execute(() -> {
            String raw;
            var installed = new ArrayList<ZygiskTargetManager.TargetApp>();
            try {
                raw = ZygiskTargetManager.readInstalledTargets(activity.getApplicationContext(), moduleRoot);
                installed.addAll(
                        ZygiskTargetManager.installedApps(activity.getApplicationContext()));
            } catch (Exception failure) {
                var detail = failure instanceof ZygiskTargetManager.Failure unavailable
                        ? unavailable.userMessage() : "无法读取 Zygisk 模块配置";
                activity.runOnUiThread(() -> {
                    if (activity.isFinishing() || activity.isDestroyed()) return;
                    onUnavailable.run();
                    if (!surface.dialog.isShowing()) return;
                    ReleaseUi.beginLayoutTransition(body);
                    error.setText("读取失败：" + detail);
                    error.setVisibility(View.VISIBLE);
                    countLabel.setText("无法读取应用");
                    list.removeAllViews();
                    list.addView(ui.emptyState("无法读取应用列表"), ui.matchWrap());
                });
                return;
            }
            activity.runOnUiThread(() -> {
                if (activity.isFinishing() || activity.isDestroyed()
                        || !surface.dialog.isShowing()) return;
                apps.clear();
                apps.addAll(installed);
                selected.clear();
                for (String line : raw.split("\\R")) {
                    String pkg = line.trim();
                    if (ZygiskTargetManager.validPackage(pkg)) selected.add(pkg);
                }
                for (String pkg : selected) {
                    boolean visible = apps.stream()
                            .anyMatch(app -> app.packageName().equals(pkg));
                    if (!visible) {
                        apps.add(new ZygiskTargetManager.TargetApp(pkg, pkg, false));
                    }
                }
                loaded[0] = true;
                search.setEnabled(true);
                confirm.setEnabled(true);
                refreshList.run();
            });
        });

        confirm.setOnClickListener(view -> {
            if (!loaded[0] || !confirm.isEnabled()) return;
            error.setVisibility(View.GONE);
            confirm.setEnabled(false);
            confirm.setText("保存中…");
            search.setEnabled(false);
            cancel.setEnabled(false);
            countLabel.setText("正在写入 Zygisk 配置…");
            String packages = String.join("\n", new TreeSet<>(selected));
            worker.execute(() -> {
                try {
                    ZygiskTargetManager.writeInstalledTargets(activity.getApplicationContext(), packages, moduleRoot);
                } catch (Exception failure) {
                    String reason = failure instanceof ZygiskTargetManager.Failure unavailable
                            ? unavailable.code() : "CONFIG_WRITE_FAILED";
                    String detail = failure instanceof ZygiskTargetManager.Failure unavailable
                            ? unavailable.userMessage() : "无法写入 Zygisk 模块配置";
                    activity.runOnUiThread(() -> {
                        if (activity.isFinishing() || activity.isDestroyed()) return;
                        loaded[0] = false;
                        onUnavailable.run();
                        ServiceEventLog.recordDiagnostic(activity, "UI_ZYGISK_TARGETS_FAILED", "",
                                "WRITE_TARGETS", reason, "IOException");
                        if (!surface.dialog.isShowing()) return;
                        ReleaseUi.beginLayoutTransition(body);
                        error.setText("保存失败：" + detail);
                        error.setVisibility(View.VISIBLE);
                        confirm.setText("保存");
                        confirm.setEnabled(false);
                        search.setEnabled(false);
                        list.removeAllViews();
                        list.addView(ui.emptyState("模块不可用，无法确认保存结果"), ui.matchWrap());
                        cancel.setEnabled(true);
                        countLabel.setText("已选择 " + selected.size() + " 个应用");
                    });
                    return;
                }
                activity.runOnUiThread(() -> {
                    if (activity.isFinishing() || activity.isDestroyed()) return;
                    surface.dialog.dismiss();
                    statuses.clear();
                    ServiceEventLog.record(activity, "UI_ZYGISK_TARGETS_SAVED");
                    Toast.makeText(activity, "目标列表已写入 Zygisk；重启目标应用后生效",
                            Toast.LENGTH_SHORT).show();
                    onSaved.run();
                });
            });
        });
    }

    private void renderApps(ReleaseUi ui, LinearLayout list, String query,
            List<ZygiskTargetManager.TargetApp> apps, Set<String> selected, TextView countLabel) {
        list.removeAllViews();
        String needle = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        int visible = 0;
        for (var app : apps) {
            String searchable = (app.label() + " " + app.packageName()).toLowerCase(Locale.ROOT);
            if (!needle.isEmpty() && !searchable.contains(needle)) continue;
            if (visible > 0) list.addView(ui.divider());
            boolean checked = selected.contains(app.packageName());
            list.addView(appRow(ui, app, checked, value -> {
                if (value) selected.add(app.packageName());
                else selected.remove(app.packageName());
                countLabel.setText("已选择 " + selected.size() + " 个应用");
            }), ui.matchWrap());
            visible++;
        }
        countLabel.setText("已选择 " + selected.size() + " 个应用");
        if (visible == 0) {
            list.addView(ui.emptyState(needle.isEmpty()
                    ? "没有可管理的已安装应用" : "没有匹配的应用"));
        }
    }

    private LinearLayout appRow(ReleaseUi ui, ZygiskTargetManager.TargetApp app,
            boolean checked, java.util.function.Consumer<Boolean> listener) {
        var row = ui.horizontal();
        row.setMinimumHeight(ui.dp(56));
        row.setPadding(ui.dp(4), ui.dp(10), ui.dp(4), ui.dp(10));
        row.addView(ui.applicationIcon(app.packageName(), app.label(), 40));
        var copy = ui.vertical();
        var title = ui.body(app.label());
        title.setMaxLines(1);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        copy.addView(title);
        copy.addView(ui.gap(4));
        var packageName = ui.text(app.packageName(), 12, ui.MUTED, ui.mono);
        packageName.setMaxLines(1);
        packageName.setEllipsize(android.text.TextUtils.TruncateAt.END);
        copy.addView(packageName);
        if (!app.installed()) {
            copy.addView(ui.gap(5));
            copy.addView(ui.badge("未找到应用", ui.WARNING_SOFT, ui.WARNING));
        }
        var copyParams = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        copyParams.setMarginStart(ui.dp(12));
        row.addView(copy, copyParams);
        var toggle = ui.switchControl(checked, true);
        toggle.setContentDescription(app.label() + "，Zygisk 伪装，"
                + (checked ? "已开启" : "已关闭"));
        toggle.setOnCheckedChangeListener((button, value) -> {
            button.setContentDescription(app.label() + "，Zygisk 伪装，"
                    + (value ? "已开启" : "已关闭"));
            listener.accept(value);
        });
        var toggleParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        toggleParams.setMarginStart(ui.dp(12));
        row.addView(toggle, toggleParams);
        row.setClickable(true);
        row.setFocusable(true);
        row.setContentDescription(app.label() + "，点按切换 Zygisk 伪装");
        row.setOnClickListener(view -> toggle.performClick());
        return row;
    }
}
