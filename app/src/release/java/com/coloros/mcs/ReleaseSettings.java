package com.coloros.mcs;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.provider.Settings;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CompoundButton;
import android.widget.ImageView;
import android.widget.LinearLayout;

/** Settings tab: page state plus the home and sub-page renderers. */
final class ReleaseSettings {
    enum Page {
        HOME("设置"), SERVICE("设备与权限"), DEVICE("设备登记"), ICONS("通知图标"),
        LIBRARY("图标库"), APPEARANCE("外观"), ADVANCED("高级设置"), ABOUT("关于");

        final String title;

        Page(String title) {
            this.title = title;
        }

        int depth() {
            return switch (this) {
                case HOME -> 0;
                case ICONS, SERVICE, APPEARANCE, ADVANCED, ABOUT -> 1;
                case LIBRARY, DEVICE -> 2;
            };
        }
    }

    interface Host {
        void render();

        void showPage(Page page);

        void toast(String message);

        String setupDescription(ReleaseDashboardState state);

        void addWallpaperCard(LinearLayout content);

        void openIconProxy();

        void openZygisk();

        void requestDelegation(CompoundButton button, boolean checked);

        void recreateForAppearance();
    }

    private final Activity activity;
    private final ReleaseUi ui;
    private final Host host;
    private final ReleaseIconPreview iconPreview;
    private final java.util.concurrent.Executor rootWorker;
    private ZygiskTargetManager.RootAccess rootAccess;
    private boolean checkingRoot;
    private boolean expandDelegation;
    private ZygiskTargetManager.Model model;
    private boolean modelPending;
    private boolean modelChecked;

    Page page = Page.HOME;

    ReleaseSettings(Activity activity, ReleaseUi ui, Host host, ReleaseIconPreview iconPreview,
            java.util.concurrent.Executor rootWorker) {
        this.activity = activity;
        this.ui = ui;
        this.host = host;
        this.iconPreview = iconPreview;
        this.rootWorker = rootWorker;
    }

    void render(ReleaseDashboardState state, LinearLayout content) {
        if (page != Page.ADVANCED) {
            expandDelegation = false;
            modelChecked = false;
        }
        switch (page) {
            case HOME -> home(state, content);
            case SERVICE -> service(state, content);
            case DEVICE -> device(state, content);
            case ICONS -> icons(state, content);
            case LIBRARY -> library(state, content);
            case APPEARANCE -> appearance(content);
            case ADVANCED -> advanced(state, content);
            case ABOUT -> about(content);
        }
    }

    private void addSymbol(LinearLayout row, int resource) {
        var icon = new ImageView(activity);
        icon.setImageResource(resource);
        icon.setColorFilter(ui.INK);
        var params = new LinearLayout.LayoutParams(ui.dp(21), ui.dp(21));
        params.setMarginEnd(ui.dp(12));
        row.addView(icon, 0, params);
    }

    private LinearLayout homeCard() {
        var card = ui.card();
        card.setPadding(ui.dp(20), ui.dp(6), ui.dp(20), ui.dp(6));
        return card;
    }

    private void home(ReleaseDashboardState state, LinearLayout content) {
        var service = homeCard();
        var toggle = serviceSwitch(state);
        addSymbol(toggle, R.drawable.ic_settings_bell);
        service.addView(toggle);
        service.addView(ui.divider());
        int restricted = (state.batteryExempt ? 0 : 1) + (state.notificationsEnabled ? 0 : 1);
        String warning = restricted > 0 ? restricted + " 项受限" : state.deviceEnrolled ? null : "未登记";
        var permissions = link(Page.SERVICE.title, null, warning, ui.WARNING,
                () -> host.showPage(Page.SERVICE));
        addSymbol(permissions, R.drawable.ic_settings_shield);
        service.addView(permissions);
        content.addView(service, ui.matchWrap());
        content.addView(ui.gap(12));

        var categories = homeCard();
        categories.addView(homeLink(Page.ICONS, R.drawable.ic_settings_notification,
                NotificationIconCatalog.mode(activity).label));
        categories.addView(ui.divider());
        categories.addView(homeLink(Page.APPEARANCE, R.drawable.ic_settings_palette, null));
        categories.addView(ui.divider());
        categories.addView(homeLink(Page.ADVANCED, R.drawable.ic_settings_gear, null));
        categories.addView(ui.divider());
        categories.addView(homeLink(Page.ABOUT, R.drawable.ic_settings_info, null));
        content.addView(categories, ui.matchWrap());
    }

    private LinearLayout homeLink(Page target, int icon, String value) {
        var row = link(target.title, null, value, ui.MUTED, () -> host.showPage(target));
        addSymbol(row, icon);
        return row;
    }

    private LinearLayout serviceSwitch(ReleaseDashboardState state) {
        return switchRow("推送服务", null, state.serviceEnabled, true, (button, checked) -> {
            if (checked) {
                activity.getSharedPreferences(ReleaseServiceController.STATE,
                        Context.MODE_PRIVATE).edit().putBoolean("enabled", true).apply();
                ReleaseServiceController.start(activity);
            } else {
                ReleaseServiceController.stop(activity);
            }
            host.render();
        });
    }

    private void appearance(LinearLayout content) {
        var selected = ReleaseAppearance.get(activity);
        var selector = ui.appearanceSelector(selected, mode -> {
            if (mode == ReleaseAppearance.get(activity)) return;
            ReleaseAppearance.set(activity, mode);
            host.recreateForAppearance();
        });
        var samples = ui.horizontal();
        for (var mode : ReleaseAppearance.Mode.values()) {
            var sample = new ImageView(activity);
            sample.setImageResource(switch (mode) {
                case SYSTEM -> R.drawable.theme_system;
                case LIGHT -> R.drawable.theme_light;
                case DARK -> R.drawable.theme_dark;
            });
            sample.setScaleType(ImageView.ScaleType.FIT_XY);
            sample.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            sample.setPadding(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(4));
            if (mode == selected) sample.setBackground(ui.round(0, ui.dp(17), ui.ACCENT, ui.dp(2)));
            sample.setOnClickListener(view -> selector.getChildAt(mode.ordinal()).performClick());
            var params = new LinearLayout.LayoutParams(0, ui.dp(94), 1);
            params.setMargins(ui.dp(5), 0, ui.dp(5), 0);
            samples.addView(sample, params);
        }
        content.addView(samples, ui.matchWrap());
        content.addView(ui.gap(10));
        content.addView(selector, ui.matchWrap());
        content.addView(ui.gap(12));
        host.addWallpaperCard(content);
    }

    private LinearLayout settingsGroup(LinearLayout content, String title) {
        var heading = ui.text(title, 13, ui.MUTED, ui.medium);
        heading.setPadding(ui.dp(16), 0, 0, ui.dp(8));
        content.addView(heading, ui.matchWrap());
        var card = homeCard();
        card.setPadding(ui.dp(18), ui.dp(4), ui.dp(18), ui.dp(4));
        content.addView(card, ui.matchWrap());
        return card;
    }

    private void service(ReleaseDashboardState state, LinearLayout content) {
        var service = settingsGroup(content, "服务必需");
        service.addView(link(Page.DEVICE.title, null,
                state.deviceEnrolled ? "已登记" : "未登记",
                state.deviceEnrolled ? ui.POSITIVE : ui.WARNING,
                () -> host.showPage(Page.DEVICE)));
        content.addView(ui.gap(18));
        var basic = settingsGroup(content, "基础权限");
        basic.addView(link("通知权限", null,
                state.notificationsEnabled ? "已允许" : "已关闭",
                state.notificationsEnabled ? ui.MUTED : ui.WARNING,
                () -> activity.startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, activity.getPackageName()))));
        basic.addView(ui.divider());
        basic.addView(link("电池优化", null, state.batteryExempt ? "不受限制" : "受限制",
                state.batteryExempt ? ui.MUTED : ui.WARNING,
                () -> activity.startActivity(
                        new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))));
        content.addView(ui.gap(18));
        var extra = settingsGroup(content, "扩展权限");
        String status = checkingRoot ? "检查中…" : rootAccess == null ? "未检查" : switch (rootAccess) {
            case GRANTED -> "已授权";
            case DENIED -> "已拒绝";
            case TIMEOUT -> "检查超时";
            case UNAVAILABLE -> "不可用";
        };
        var root = link("Root 权限", null, status,
                rootAccess == ZygiskTargetManager.RootAccess.GRANTED ? ui.POSITIVE : ui.MUTED,
                this::checkRootAccess);
        root.setEnabled(!checkingRoot);
        extra.addView(root);
    }

    private void checkRootAccess() {
        if (checkingRoot) return;
        checkingRoot = true;
        rootAccess = null;
        host.render();
        rootWorker.execute(() -> {
            var result = ZygiskTargetManager.checkRootAccess();
            activity.runOnUiThread(() -> {
                if (activity.isFinishing() || activity.isDestroyed()) return;
                checkingRoot = false;
                rootAccess = result;
                if (page == Page.SERVICE) host.render();
            });
        });
    }

    private void device(ReleaseDashboardState state, LinearLayout content) {
        var device = ui.card();
        device.addView(ui.keyValue("登记状态", state.deviceEnrolled ? "已登记" : "未登记"));
        device.addView(ui.gap(10));
        device.addView(ui.keyValue("连接区域", state.region.flag + " " + state.region.code));
        if (!state.deviceEnrolled || !"SETUP_COMPLETE".equals(state.setupStatus)) {
            device.addView(ui.gap(12));
            device.addView(ui.body(host.setupDescription(state), 13, 0));
            device.addView(ui.gap(12));
            var configure = ui.button("完成登记", true);
            configure.setEnabled(!"ENROLLING_CN".equals(state.setupStatus)
                    && !"VALIDATING".equals(state.setupStatus)
                    && !"CHECKING_PROTOCOL".equals(state.setupStatus));
            configure.setOnClickListener(view -> {
                ServiceEventLog.record(activity, "UI_SETUP_REQUESTED");
                ReleaseSetup.configure(activity);
                host.toast("正在登记");
                host.render();
            });
            device.addView(configure, ui.matchWrap());
        }
        content.addView(device, ui.matchWrap());
    }

    private void icons(ReleaseDashboardState state, LinearLayout content) {
        var preview = iconPreview.stage();
        content.addView(preview, ui.matchWrap());
        content.addView(ui.gap(14));
        var icons = ui.card();
        var divider = ui.divider();
        var color = switchRow("图标着色", null,
                NotificationIconCatalog.colorizeEnabled(activity), true, (button, checked) -> {
                    NotificationIconCatalog.setColorizeEnabled(activity, checked);
                    host.render();
                    iconPreview.refreshStage();
                });
        color.setVisibility(NotificationIconCatalog.mode(activity)
                == NotificationIconCatalog.Mode.ANIP ? View.VISIBLE : View.GONE);
        divider.setVisibility(color.getVisibility());
        content.addView(ui.iconModeSelector(NotificationIconCatalog.mode(activity), mode -> {
            NotificationIconCatalog.setMode(activity, mode);
            iconPreview.refreshStage();
            color.setVisibility(mode == NotificationIconCatalog.Mode.ANIP ? View.VISIBLE : View.GONE);
            divider.setVisibility(color.getVisibility());
        }), ui.matchWrap());
        content.addView(ui.gap(12));
        icons.addView(color);
        icons.addView(divider);
        icons.addView(link("预览其他应用", null, null, ui.MUTED, iconPreview::show));
        content.addView(icons, ui.matchWrap());
        content.addView(ui.gap(12));
        var library = ui.card();
        library.addView(link(Page.LIBRARY.title, null, iconStatus(state), ui.MUTED,
                () -> host.showPage(Page.LIBRARY)));
        content.addView(library, ui.matchWrap());
    }

    private String iconStatus(ReleaseDashboardState state) {
        return switch (state.iconStatus) {
            case "ready" -> "已是最新";
            case "cached" -> "使用本地图标库";
            case "updating" -> "正在更新";
            case "update_failed" -> "更新失败";
            case "interrupted" -> "更新中断";
            default -> "尚未更新";
        };
    }

    private void library(ReleaseDashboardState state, LinearLayout content) {
        var summary = ui.card();
        var heading = ui.settingRow("更新状态", iconStatus(state), null, false);
        addSymbol(heading, R.drawable.ic_log_download);
        summary.addView(heading);
        summary.addView(ui.gap(12));
        var update = ui.button("更新图标库", true);
        update.setEnabled(!"updating".equals(state.iconStatus));
        update.setOnClickListener(view -> {
            boolean accepted = NotificationIconCatalog.forceRefresh(activity);
            ServiceEventLog.record(activity, accepted ? "UI_ICON_REFRESH_REQUESTED"
                    : "UI_ICON_REFRESH_REJECTED");
            host.toast(accepted ? "正在后台更新图标库" : "更新过于频繁或正在进行");
            host.render();
        });
        summary.addView(update, ui.matchWrap());
        content.addView(summary, ui.matchWrap());
        content.addView(ui.gap(12));
        var library = ui.card();
        String iconProxy = NotificationIconCatalog.proxy(activity);
        library.addView(link("下载线路", iconProxy.isEmpty() ? "GitHub 直连" : iconProxy,
                null, ui.MUTED, host::openIconProxy));
        library.addView(ui.divider());
        library.addView(ui.gap(12));
        library.addView(ui.keyValue("上次成功", ReleaseUi.date(state.iconLastSuccess)));
        library.addView(ui.gap(10));
        library.addView(ui.keyValue("上次尝试", ReleaseUi.date(state.iconLastAttempt)));
        content.addView(library, ui.matchWrap());
    }

    private void advanced(ReleaseDashboardState state, LinearLayout content) {
        var advanced = ui.card();
        advanced.setPadding(ui.dp(18), 0, ui.dp(18), 0);
        advanced.addView(link("推送区域", null, ServiceRegion.selection(activity).label,
                ui.MUTED, this::chooseRegion), ui.matchWrap());
        advanced.addView(ui.divider());
        var row = ui.horizontal();
        row.setMinimumHeight(ui.dp(66));
        row.addView(ui.settingTitle("通知委托"));
        row.addView(ui.gap(8));
        var root = ui.badge("Root", ui.RULE, ui.MUTED);
        root.setPadding(ui.dp(6), ui.dp(3), ui.dp(6), ui.dp(3));
        root.setBackground(ui.round(ui.RULE, ui.dp(6), 0, 0));
        row.addView(root);
        row.addView(ui.gap(0), new LinearLayout.LayoutParams(0, 0, 1));
        row.addView(ui.settingsToggle("通知委托（Root）", state.delegationEnabled,
                android.os.Build.VERSION.SDK_INT >= 29, (button, checked) -> {
                    expandDelegation = checked && !state.delegationEnabled;
                    host.requestDelegation(button, checked);
                }));
        advanced.addView(row, ui.matchWrap());
        var details = ui.horizontal();
        if (state.delegationEnabled || state.delegationRevoking) {
            var summary = ui.body(state.delegationSummary, 12, 0);
            summary.setPadding(0, 0, 0, ui.dp(10));
            details.addView(summary, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        }
        if (state.delegationEnabled) {
            var reconfigure = ui.textButton("重新配置");
            reconfigure.setPadding(ui.dp(10), 0, 0, ui.dp(10));
            reconfigure.setMinimumHeight(ui.dp(48));
            reconfigure.setOnClickListener(view -> {
                ServiceEventLog.record(activity, "UI_DELEGATION_RETRY_REQUESTED");
                RootNotificationDelegation.reconcile(activity, true);
                host.toast("已请求重新配置");
                host.render();
            });
            details.addView(reconfigure);
        }
        if (details.getChildCount() > 0) {
            advanced.addView(details, ui.matchWrap());
            if (expandDelegation) expandDetails(details);
        }
        expandDelegation = false;
        advanced.addView(ui.divider());
        if (!modelChecked && !modelPending) loadModel(null);
        var modelRow = link("伪装机型", null, model == null ? null : model.label, ui.MUTED, this::chooseModel);
        modelRow.setEnabled(model != null && !modelPending);
        if (!modelRow.isEnabled()) modelRow.setAlpha(.5f);
        advanced.addView(modelRow, ui.matchWrap());
        advanced.addView(ui.divider());
        var targets = link("Zygisk 目标应用", null, ZygiskTargetManager.cachedCount(activity),
                ui.MUTED, host::openZygisk);
        targets.setMinimumHeight(ui.dp(66));
        advanced.addView(targets, ui.matchWrap());
        content.addView(advanced, ui.matchWrap());
    }

    void invalidateModel() {
        modelChecked = false;
    }

    private void chooseRegion() {
        var choices = ServiceRegion.Selection.values();
        String[] labels = new String[choices.length];
        for (int index = 0; index < choices.length; index++) labels[index] = choices[index].label;
        var dialog = new android.app.AlertDialog.Builder(activity)
                .setTitle("推送区域")
                .setSingleChoiceItems(labels, ServiceRegion.selection(activity).ordinal(), null)
                .setNegativeButton("取消", null)
                .setPositiveButton("保存", null)
                .create();
        dialog.setOnShowListener(ignored -> dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(view -> {
                    try {
                        ReleaseSetup.selectRegion(activity, choices[dialog.getListView().getCheckedItemPosition()]);
                        dialog.dismiss();
                        host.render();
                    } catch (IllegalStateException failure) {
                        host.toast("SETUP_RUNNING".equals(failure.getMessage())
                                ? "正在登记设备，请稍后再试" : "无法保存推送区域");
                    }
                }));
        dialog.show();
    }

    private void loadModel(ZygiskTargetManager.Model requested) {
        modelPending = true;
        rootWorker.execute(() -> {
            ZygiskTargetManager.Model result = null;
            try {
                result = ZygiskTargetManager.configureModel(requested);
            } catch (ZygiskTargetManager.Failure failure) {
                if (requested != null) activity.runOnUiThread(() -> host.toast(failure.userMessage()));
            }
            var resolved = result;
            activity.runOnUiThread(() -> {
                if (activity.isDestroyed() || activity.isFinishing()) return;
                modelPending = false;
                modelChecked = requested == null || resolved != null;
                model = resolved;
                if (page == Page.ADVANCED) host.render();
            });
        });
    }

    private void chooseModel() {
        if (model == null || modelPending) return;
        var models = ZygiskTargetManager.Model.values();
        String[] labels = new String[models.length];
        for (int index = 0; index < models.length; index++) labels[index] = models[index].label;
        new android.app.AlertDialog.Builder(activity)
                .setTitle("伪装机型")
                .setSingleChoiceItems(labels, model.ordinal(), (dialog, index) -> {
                    dialog.dismiss();
                    if (models[index] == model) return;
                    loadModel(models[index]);
                    host.render();
                }).show();
    }

    private void expandDetails(View details) {
        details.getLayoutParams().height = 0;
        details.setAlpha(0f);
        androidx.core.view.OneShotPreDrawListener.add(details, () -> {
            details.measure(View.MeasureSpec.makeMeasureSpec(details.getWidth(), View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            int height = details.getMeasuredHeight();
            var motion = android.animation.ValueAnimator.ofFloat(0f, 1f);
            motion.setDuration(ReleaseUi.MOTION_CONTENT_MS);
            motion.setInterpolator(new android.view.animation.DecelerateInterpolator());
            motion.addUpdateListener(animation -> {
                float progress = (float) animation.getAnimatedValue();
                details.setAlpha(progress);
                details.getLayoutParams().height = progress == 1f
                        ? ViewGroup.LayoutParams.WRAP_CONTENT : Math.round(height * progress);
                details.requestLayout();
            });
            motion.start();
        });
    }

    private void about(LinearLayout content) {
        var brand = ui.vertical();
        brand.setGravity(android.view.Gravity.CENTER);
        brand.setPadding(0, ui.dp(24), 0, ui.dp(24));
        var logo = new ImageView(activity);
        logo.setImageResource(R.mipmap.ic_launcher);
        brand.addView(logo, new LinearLayout.LayoutParams(ui.dp(72), ui.dp(72)));
        brand.addView(ui.gap(12));
        var name = ui.text(activity.getString(R.string.opush_name), 24, ui.INK, ui.medium);
        name.setGravity(android.view.Gravity.CENTER);
        brand.addView(name, ui.matchWrap());
        content.addView(brand, ui.matchWrap());
        var summary = ui.card();
        summary.setPadding(ui.dp(18), ui.dp(16), ui.dp(18), ui.dp(4));
        summary.addView(ui.settingRow("版本", null,
                ui.text(BuildConfig.VERSION_NAME, 15, ui.MUTED, ui.regular), false));
        summary.addView(ui.gap(14));
        summary.addView(ui.divider());
        summary.addView(ui.gap(14));
        summary.addView(ui.settingRow("兼容 SDK 版本", null,
                ui.text(BuildConfig.MCS_VERSION_NAME + " · " + BuildConfig.MCS_VERSION_CODE, 15, ui.MUTED, ui.regular), false));
        summary.addView(ui.gap(14));
        String project = "walkonbothsides/OPush";
        addGithubLink(summary, "项目主页", project, project);
        content.addView(summary, ui.matchWrap());
        content.addView(ui.gap(22));
        var credits = settingsGroup(content, "致谢");
        addGithubLink(credits, "NihilityT/MiPushFramework", null, "NihilityT/MiPushFramework");
        addGithubLink(credits, "magisk317/MiPushFramework", null, "magisk317/MiPushFramework");
        addGithubLink(credits, "Mangi-11", null, "Mangi-11");
        addGithubLink(credits, "HMSPush", null, "fei-ke/HMSPush");
        addGithubLink(credits, "Android Notification Icon Project (ANIP)", "Android 通知图标适配计划",
                "BetterAndroid/android-notification-icon-project");
        addGithubLink(credits, "toorux", "应用图标设计规划", "toorux?tab=repositories");
        addGithubLink(credits, "Material Components for Android", null,
                "material-components/material-components-android");
        addGithubLink(credits, "Geist", null, "vercel/geist-font");
    }

    private void addGithubLink(LinearLayout group, String title, String description, String path) {
        if (group.getChildCount() > 0) group.addView(ui.divider());
        var arrow = new ImageView(activity);
        arrow.setImageResource(R.drawable.ic_arrow_back);
        arrow.setRotation(135f);
        arrow.setColorFilter(ui.MUTED);
        var row = ui.settingRow(title, description, arrow, false);
        row.setMinimumHeight(ui.dp(56));
        row.setPadding(0, ui.dp(12), 0, ui.dp(12));
        row.setFocusable(true);
        row.setContentDescription(description == null ? title : title + "，" + description);
        row.setOnClickListener(view -> {
            try {
                activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/" + path)));
            } catch (ActivityNotFoundException | SecurityException unavailable) {
                host.toast("无法打开链接");
            }
        });
        group.addView(row);
    }

    private LinearLayout link(String title, String description, String value, int color,
            Runnable action) {
        var trailing = ui.horizontal();
        trailing.setBaselineAligned(false);
        if (value != null) {
            trailing.addView(ui.text(value, 12, color, ui.regular));
            trailing.addView(ui.gap(6));
        }
        var arrow = new ImageView(activity);
        arrow.setImageResource(R.drawable.ic_expand_more);
        arrow.setColorFilter(ui.MUTED);
        arrow.setRotation(-90f);
        trailing.addView(arrow, new LinearLayout.LayoutParams(ui.dp(18), ui.dp(18)));
        trailing.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        var row = ui.settingRow(title, description, trailing, false);
        row.setMinimumHeight(ui.dp(56));
        row.setContentDescription(title + (description == null ? "" : "，" + description)
                + (value == null ? "" : "，" + value));
        row.setFocusable(true);
        row.setOnClickListener(view -> action.run());
        return row;
    }

    private LinearLayout switchRow(String title, String description, boolean checked,
            boolean enabled, CompoundButton.OnCheckedChangeListener listener) {
        return switchRow(title, description, checked, enabled, true, listener);
    }

    private LinearLayout switchRow(String title, String description, boolean checked,
            boolean enabled, boolean rowClickable,
            CompoundButton.OnCheckedChangeListener listener) {
        var row = ui.switchSettingRow(title, description, checked, enabled, rowClickable, listener);
        row.setMinimumHeight(ui.dp(56));
        return row;
    }
}
