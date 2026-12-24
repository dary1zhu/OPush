package com.coloros.mcs;

import static org.junit.Assert.*;

import android.view.View;
import android.view.ViewGroup;
import android.widget.CompoundButton;
import android.widget.TextView;
import java.util.function.Predicate;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 32)
public class ReleaseSettingsLayoutTest {
    @Test public void categoriesKeepControlsOnTheirOwnPages() {
        var controller = Robolectric.buildActivity(ReleaseActivity.class);
        var activity = controller.get();
        activity.getPreferences(0).edit().putInt("release_console_tab", 3).commit();
        controller.setup();
        try {
            var root = activity.getWindow().getDecorView();
            var status = org.robolectric.util.ReflectionHelpers.<TextView>getField(activity, "headerStatus");
            assertNotNull(text(root, "设置"));
            assertEquals(View.VISIBLE, ((View) status.getParent()).getVisibility());
            assertNotNull(text(root, "设备与权限"));
            assertNotNull(text(root, "外观"));
            assertNotNull(text(root, NotificationIconCatalog.mode(activity).label));
            assertNull(text(root, BuildConfig.VERSION_NAME));
            assertEquals(1, count(root, "推送服务"));
            assertNull(text(root, "更新图标库"));
            assertNull(text(root, "通知委托"));
            open(root, "设备与权限");
            settleMotion();
            status = org.robolectric.util.ReflectionHelpers.getField(activity, "headerStatus");
            assertEquals(View.GONE, ((View) status.getParent()).getVisibility());
            assertNotNull(text(root, "服务必需"));
            assertNotNull(text(root, "基础权限"));
            var permissionHeading = (TextView) text(root, "扩展权限");
            assertNotNull(permissionHeading);
            assertNotNull(text(root, "Root 权限"));
            assertNotNull(text(root, "未检查"));
            assertNotNull(text(root, "电池优化"));
            assertNotNull(text(root, "通知权限"));
            assertNull(text(root, "推送服务"));
            assertNull(text(root, "通知委托"));
            open(root, "设备登记");
            assertNotNull(text(root, "连接区域"));
            activity.onBackPressed();
            settleMotion();
            assertNotNull(text(root, "通知权限"));
            activity.onBackPressed();
            settleMotion();
            open(root, "高级设置");
            assertNotNull(text(root, "通知委托"));
            assertNotNull(text(root, "Root"));
            assertNotNull(text(root, "Zygisk 目标应用"));
            assertAdvancedGroups(root);
            var moduleHeading = (TextView) text(root, "Zygisk 辅助模块");
            assertEquals(permissionHeading.getTextSize(), moduleHeading.getTextSize(), .01f);
            assertEquals(permissionHeading.getCurrentTextColor(), moduleHeading.getCurrentTextColor());
            assertEquals(permissionHeading.getTypeface(), moduleHeading.getTypeface());
            assertEquals(permissionHeading.getPaddingLeft(), moduleHeading.getPaddingLeft());
            assertEquals(permissionHeading.getPaddingBottom(), moduleHeading.getPaddingBottom());
            View model = text(root, "伪装机型");
            assertNotNull(model);
            while (!model.isClickable()) model = (View) model.getParent();
            assertFalse(model.isEnabled());
            assertFalse(clickableRow(root, "Zygisk 目标应用").isEnabled());
            assertNull(text(root, "重新配置"));
            activity.onBackPressed();
            settleMotion();
            open(root, "关于");
            assertNotNull(text(root, "版本"));
            assertNotNull(text(root, "兼容 SDK 版本"));
            assertEquals(android.view.Gravity.CENTER,
                    ((TextView) text(root, "OPush")).getGravity() & android.view.Gravity.CENTER);
            assertNotNull(text(root, BuildConfig.VERSION_NAME));
            var versionLabel = (TextView) text(root, "版本");
            var versionValue = (TextView) text(root, BuildConfig.VERSION_NAME);
            assertNotEquals(versionLabel.getCurrentTextColor(), versionValue.getCurrentTextColor());
            assertTrue(versionValue.getTextSize() < versionLabel.getTextSize());
            assertFalse(versionValue.getTypeface() != null && versionValue.getTypeface().isBold());
            assertNotNull(text(root, "致谢"));
            assertNotNull(text(root, "Android 通知图标适配计划"));
            assertNotNull(text(root, "应用图标设计规划"));
            assertGithubLink(activity, root, "项目主页", "walkonbothsides/OPush");
            assertGithubLink(activity, root, "NihilityT/MiPushFramework", "NihilityT/MiPushFramework");
            assertGithubLink(activity, root, "magisk317/MiPushFramework", "magisk317/MiPushFramework");
            assertGithubLink(activity, root, "Mangi-11", "Mangi-11");
            assertGithubLink(activity, root, "HMSPush", "fei-ke/HMSPush");
            assertGithubLink(activity, root, "Android Notification Icon Project (ANIP)",
                    "BetterAndroid/android-notification-icon-project");
            assertGithubLink(activity, root, "toorux", "toorux?tab=repositories");
            assertGithubLink(activity, root, "Material Components for Android",
                    "material-components/material-components-android");
            assertGithubLink(activity, root, "Geist", "vercel/geist-font");
        } finally {
            controller.pause().stop().destroy();
        }
    }

    private static ReleaseStoneLayout enclosingCard(View view) {
        assertNotNull(view);
        while (view != null && !(view instanceof ReleaseStoneLayout)) {
            var parent = view.getParent();
            view = parent instanceof View ? (View) parent : null;
        }
        assertNotNull(view);
        return (ReleaseStoneLayout) view;
    }

    private static void assertAdvancedGroups(View root) {
        var region = enclosingCard(text(root, "推送区域"));
        var delegation = enclosingCard(text(root, "通知委托"));
        var zygisk = enclosingCard(text(root, "伪装机型"));
        assertSame(zygisk, enclosingCard(text(root, "Zygisk 目标应用")));
        assertNotSame(region, delegation);
        assertNotSame(region, zygisk);
        assertNotSame(delegation, zygisk);
        assertSame(delegation.getParent(), zygisk.getParent());
        var remainder = (ViewGroup) delegation.getParent();
        assertSame(region.getParent(), remainder.getParent());
        assertTrue(remainder.indexOfChild(delegation) < remainder.indexOfChild(zygisk));
        View heading = text(root, "Zygisk 辅助模块");
        assertNotNull(heading);
        assertSame(remainder, heading.getParent());
        assertEquals(remainder.indexOfChild(zygisk) - 1, remainder.indexOfChild(heading));
        assertTrue(heading.isAccessibilityHeading());
        assertEquals(1, count(root, "Zygisk 辅助模块"));
        assertEquals(1, count(root, "推送区域"));
        assertEquals(1, count(root, "通知委托"));
        assertEquals(1, count(root, "伪装机型"));
        assertEquals(1, count(root, "Zygisk 目标应用"));
    }

    static final class FakeZygiskModule implements ZygiskTargetManager.RootRunner {
        volatile String config = "# synthetic module\nprofile=oplus\nobserve=false\nspoof=on\n";
        volatile String failure;
        final java.util.concurrent.atomic.AtomicInteger reads = new java.util.concurrent.atomic.AtomicInteger();
        final java.util.concurrent.atomic.AtomicInteger writes = new java.util.concurrent.atomic.AtomicInteger();

        @Override public String run(String script) throws ZygiskTargetManager.Failure {
            assertTrue(script.contains("opushProfiles=oplus,find_n6"));
            assertTrue(script.contains("$module/remove"));
            if (script.contains("cat ")) {
                reads.incrementAndGet();
                if (failure != null) throw new ZygiskTargetManager.Failure(failure, "测试模块不可用");
                return config;
            }
            if (failure != null) throw new ZygiskTargetManager.Failure(failure, "测试模块不可用");
            String start = "printf '%s' '";
            int from = script.indexOf(start);
            assertTrue(from >= 0);
            int to = script.indexOf("' > \"$tmp\"", from + start.length());
            assertTrue(to > from);
            config = script.substring(from + start.length(), to);
            writes.incrementAndGet();
            return "";
        }
    }

    static void useFakeZygiskModule(ReleaseActivity activity, FakeZygiskModule module) {
        org.robolectric.util.ReflectionHelpers.setField(activity, "moduleRoot", module);
    }

    static void awaitZygisk(ReleaseActivity activity) throws Exception {
        var worker = org.robolectric.util.ReflectionHelpers.<java.util.concurrent.ExecutorService>
                getField(activity, "zygiskWorker");
        worker.submit(() -> {}).get(10, java.util.concurrent.TimeUnit.SECONDS);
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
    }

    static View clickableRow(View root, String label) {
        View row = text(root, label);
        assertNotNull(row);
        while (!row.isClickable()) row = (View) row.getParent();
        return row;
    }

    private static void assertModuleRows(View root, boolean available) {
        for (String label : new String[]{"伪装机型", "Zygisk 目标应用"}) {
            View row = clickableRow(root, label);
            assertEquals(label, available, row.isEnabled());
            assertEquals(label, available ? 1f : .5f, row.getAlpha(), .01f);
            assertEquals(label, available, row.createAccessibilityNodeInfo().isEnabled());
        }
    }

    @Test public void targetAndModelShareModuleDetectionAcrossRefreshAndStaleClick() throws Exception {
        var controller = Robolectric.buildActivity(ReleaseActivity.class);
        var activity = controller.get();
        activity.getPreferences(0).edit().putInt("release_console_tab", 3).commit();
        var module = new FakeZygiskModule();
        module.failure = "MODULE_MISSING";
        useFakeZygiskModule(activity, module);
        controller.setup();
        var gate = new java.util.concurrent.CountDownLatch(1);
        var worker = org.robolectric.util.ReflectionHelpers.<java.util.concurrent.ExecutorService>
                getField(activity, "zygiskWorker");
        worker.submit(() -> {
            try { gate.await(10, java.util.concurrent.TimeUnit.SECONDS); }
            catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); }
        });
        try {
            var root = activity.getWindow().getDecorView();
            open(root, "高级设置");
            settleMotion();
            assertAdvancedGroups(root);
            assertModuleRows(root, false);
            assertEquals("检查中…", clickableRow(root, "Zygisk 目标应用").getStateDescription());
            var priorDialog = org.robolectric.shadows.ShadowDialog.getLatestDialog();
            clickableRow(root, "Zygisk 目标应用").performClick();
            assertSame(priorDialog, org.robolectric.shadows.ShadowDialog.getLatestDialog());
            gate.countDown();
            awaitZygisk(activity);
            assertModuleRows(root, false);
            assertEquals("Zygisk 模块不可用", clickableRow(root, "Zygisk 目标应用").getStateDescription());
            int reads = module.reads.get();
            var settings = org.robolectric.util.ReflectionHelpers.<ReleaseSettings>getField(activity, "settings");

            for (String failure : new String[]{"ROOT_DENIED", "MODULE_DISABLED", null}) {
                module.failure = failure;
                settings.invalidateModel();
                org.robolectric.util.ReflectionHelpers.callInstanceMethod(activity, "render");
                awaitZygisk(activity);
                assertModuleRows(root, failure == null);
                assertEquals(++reads, module.reads.get()); // one probe for both settings rows
                assertAdvancedGroups(root);
            }
            module.config = "profile=unknown\nspoof=on\n";
            settings.invalidateModel();
            org.robolectric.util.ReflectionHelpers.callInstanceMethod(activity, "render");
            awaitZygisk(activity);
            assertModuleRows(root, false);
            module.config = "profile=oplus\nspoof=on\n";
            settings.invalidateModel();
            org.robolectric.util.ReflectionHelpers.callInstanceMethod(activity, "render");
            awaitZygisk(activity);
            assertModuleRows(root, true);

            // Module disappears after the shared successful detection: the actual
            // editor read must fail closed rather than loading a local editable cache.
            module.failure = "MODULE_MISSING";
            clickableRow(root, "Zygisk 目标应用").performClick();
            awaitZygisk(activity);
            var dialog = org.robolectric.shadows.ShadowDialog.getLatestDialog();
            assertTrue(dialog.isShowing());
            var decor = dialog.getWindow().getDecorView();
            assertFalse(text(decor, "保存").isEnabled());
            assertNotNull(text(decor, "无法读取应用列表"));
            assertModuleRows(root, false);
            assertEquals(0, module.writes.get());
            text(decor, "取消").performClick();
        } finally {
            gate.countDown();
            controller.pause().stop().destroy();
        }
    }

    @Test public void groupedModelRowStillOpensModelChooserWhenAvailable() throws Exception {
        var controller = Robolectric.buildActivity(ReleaseActivity.class);
        var activity = controller.get();
        activity.getPreferences(0).edit().putInt("release_console_tab", 3).commit();
        useFakeZygiskModule(activity, new FakeZygiskModule());
        controller.setup();
        try {
            var root = activity.getWindow().getDecorView();
            open(root, "高级设置");
            settleMotion();
            awaitZygisk(activity);
            // The completion can arrive while the old page transition defers render.
            // Drain both the navigation and the module worker before asserting live rows.
            settleMotion();
            org.robolectric.util.ReflectionHelpers.callInstanceMethod(activity, "render");
            awaitZygisk(activity);
            var settings = org.robolectric.util.ReflectionHelpers.<ReleaseSettings>getField(activity, "settings");
            org.robolectric.util.ReflectionHelpers.callInstanceMethod(activity, "render");
            assertModuleRows(root, true);
            assertAdvancedGroups(root);
            open(root, "伪装机型");
            var dialog = org.robolectric.shadows.ShadowDialog.getLatestDialog();
            assertTrue(dialog.isShowing());
            assertFalse(dialog instanceof android.app.AlertDialog);
            var decor = dialog.getWindow().getDecorView();
            for (var candidate : ZygiskTargetManager.Model.values()) {
                var choice = (android.widget.RadioButton) text(decor, candidate.label);
                assertNotNull(candidate.label, choice);
                assertEquals(candidate == ZygiskTargetManager.Model.ONEPLUS, choice.isChecked());
                assertTrue(choice.createAccessibilityNodeInfo().isCheckable());
            }
            assertNotNull(text(decor, "取消"));
            text(decor, "取消").performClick(); // Never write a model profile.
            assertFalse(dialog.isShowing());
            assertEquals(ZygiskTargetManager.Model.ONEPLUS,
                    org.robolectric.util.ReflectionHelpers.getField(settings, "model"));
        } finally {
            controller.pause().stop().destroy();
        }
    }

    @Test public void iconPreviewModeAndLibraryStatusAreGroupedAndPreserveFocusOnRefresh() {
        var controller = Robolectric.buildActivity(ReleaseActivity.class);
        var activity = controller.get();
        activity.getPreferences(0).edit().putInt("release_console_tab", 3).commit();
        NotificationIconCatalog.setMode(activity, NotificationIconCatalog.Mode.ORIGINAL);
        controller.setup();
        try {
            var root = activity.getWindow().getDecorView();
            open(root, "通知图标");
            settleMotion();
            var anip = (android.widget.RadioButton) text(root, "ANIP 适配图标");
            var preview = enclosingCard(text(root, "通知预览"));
            assertSame(preview, enclosingCard(anip));
            assertSame(preview, enclosingCard(text(root, "预览其他应用")));
            assertNotSame(preview, enclosingCard(text(root, "图标库")));
            org.robolectric.util.ReflectionHelpers.callInstanceMethod(activity, "render");
            assertSame(anip, text(root, "ANIP 适配图标"));
            anip.performClick();
            assertEquals(NotificationIconCatalog.Mode.ANIP, NotificationIconCatalog.mode(activity));
            org.robolectric.util.ReflectionHelpers.callInstanceMethod(activity, "render");
            assertSame(anip, text(root, "ANIP 适配图标"));
            assertTrue(anip.isChecked());
            settleMotion();
            assertSame(preview, enclosingCard(text(root, "图标着色")));
            open(root, "图标库");
            settleMotion();
            var status = enclosingCard(text(root, "更新状态"));
            var route = enclosingCard(text(root, "下载线路"));
            var history = enclosingCard(text(root, "更新记录"));
            assertSame(status, enclosingCard(text(root, "更新图标库")));
            assertSame(history, enclosingCard(text(root, "上次成功")));
            assertSame(history, enclosingCard(text(root, "上次尝试")));
            assertNotSame(status, route);
            assertSame(route, history);
            assertNotSame(status, history);
            var previous = NotificationIconCatalog.proxy(activity);
            open(root, "下载线路");
            var dialog = org.robolectric.shadows.ShadowDialog.getLatestDialog();
            text(dialog.getWindow().getDecorView(), "取消").performClick();
            assertFalse(dialog.isShowing());
            assertEquals(previous, NotificationIconCatalog.proxy(activity));
            activity.onBackPressed();
            settleMotion();
            assertNotNull(text(root, "通知预览"));
        } finally {
            controller.pause().stop().destroy();
        }
    }

    @Test @Config(qualifiers = "w320dp-h568dp-night")
    public void appearanceAndIconLibraryWrapAtLargeFontOnSmallDarkScreen() {
        org.robolectric.RuntimeEnvironment.setFontScale(1.6f);
        var controller = Robolectric.buildActivity(ReleaseActivity.class);
        var activity = controller.get();
        activity.getPreferences(0).edit().putInt("release_console_tab", 3).commit();
        ReleaseAppearance.set(activity, ReleaseAppearance.Mode.SYSTEM);
        controller.setup();
        try {
            var root = activity.getWindow().getDecorView();
            open(root, "外观");
            settleMotion();
            int width = Math.round(320 * activity.getResources().getDisplayMetrics().density);
            int height = Math.round(568 * activity.getResources().getDisplayMetrics().density);
            layoutRoot(root, width, height);
            var theme = enclosingCard(text(root, "主题模式"));
            var wallpaperCard = enclosingCard(text(root, "自定义壁纸"));
            assertNotSame(theme, wallpaperCard);
            assertSame(wallpaperCard, enclosingCard(text(root, "选择照片")));
            var system = (android.widget.RadioButton) text(root, "跟随系统");
            var group = (android.widget.RadioGroup) system.getParent();
            assertEquals(android.widget.RadioGroup.VERTICAL, group.getOrientation());
            assertEquals(3, group.getChildCount());
            assertTrue(system.isChecked());
            for (int i = 0; i < group.getChildCount(); i++) {
                var choice = (android.widget.RadioButton) group.getChildAt(i);
                assertSame(theme, enclosingCard(choice));
                assertNotNull(choice.getCompoundDrawablesRelative()[0]);
                assertTrue(choice.getMeasuredHeight() >= Math.round(48 * activity.getResources().getDisplayMetrics().density));
                assertTrue(choice.getMeasuredWidth() <= group.getMeasuredWidth());
            }
            activity.onBackPressed();
            settleMotion();
            open(root, "通知图标");
            settleMotion();
            layoutRoot(root, width, height);
            var time = (TextView) text(root, "刚刚");
            assertNotNull(time);
            var meta = (ViewGroup) time.getParent();
            assertEquals(Math.round(10 * activity.getResources().getDisplayMetrics().density), meta.getPaddingEnd());
            assertEquals(1, time.getMaxLines());
            assertTrue(time.getMeasuredWidth() > 0);
            assertTrue(time.getRight() <= meta.getWidth() - meta.getPaddingEnd());
            open(root, "图标库");
            settleMotion();
            layoutRoot(root, width, height);
            var summary = enclosingCard(text(root, "更新状态"));
            var detail = enclosingCard(text(root, "下载线路"));
            assertNotSame(summary, detail);
            assertSame(detail, enclosingCard(text(root, "更新记录")));
            assertSame(detail, enclosingCard(text(root, "上次成功")));
            assertSame(detail, enclosingCard(text(root, "上次尝试")));
            assertTrue(text(root, "更新图标库").getMeasuredHeight() > 0);
            assertTrue(text(root, "下载线路").getMeasuredWidth() > 0);
        } finally {
            controller.pause().stop().destroy();
            org.robolectric.RuntimeEnvironment.setFontScale(1f);
        }
    }

    @Test public void aboutRestoresOriginalBrandAndSingleAcknowledgmentsCard() {
        var controller = Robolectric.buildActivity(ReleaseActivity.class);
        var activity = controller.get();
        activity.getPreferences(0).edit().putInt("release_console_tab", 3).commit();
        controller.setup();
        try {
            var root = activity.getWindow().getDecorView();
            open(root, "关于");
            settleMotion();
            var ui = new ReleaseUi(activity);
            var brand = (ViewGroup) text(root, "OPush").getParent();
            assertEquals(ui.dp(24), brand.getPaddingTop());
            assertEquals(ui.dp(24), brand.getPaddingBottom());
            assertTrue(brand.getChildAt(0) instanceof android.widget.ImageView);
            assertEquals(ui.dp(72), brand.getChildAt(0).getLayoutParams().width);
            assertEquals(ui.dp(72), brand.getChildAt(0).getLayoutParams().height);
            var summary = enclosingCard(text(root, "版本"));
            assertEquals(ui.dp(16), summary.getPaddingTop());
            assertEquals(ui.dp(4), summary.getPaddingBottom());
            assertSame(summary, enclosingCard(text(root, "兼容 SDK 版本")));
            assertSame(summary, enclosingCard(text(root, "项目主页")));
            assertNotNull(text(root, "致谢"));
            assertSame(enclosingCard(text(root, "NihilityT/MiPushFramework")),
                    enclosingCard(text(root, "Geist")));
            assertNull(text(root, "设计与组件"));
        } finally {
            controller.pause().stop().destroy();
        }
    }

    @Test @Config(qualifiers = "w450dp-h800dp-notnight")
    public void themePreviewTilesAreExclusiveAndPersistSelectionThroughTheSettingsEntry() {
        var controller = Robolectric.buildActivity(ReleaseActivity.class);
        var activity = controller.get();
        activity.getPreferences(0).edit().putInt("release_console_tab", 3).commit();
        ReleaseAppearance.set(activity, ReleaseAppearance.Mode.SYSTEM);
        controller.setup();
        try {
            var root = activity.getWindow().getDecorView();
            open(root, "外观");
            settleMotion();
            layoutRoot(root, Math.round(450 * activity.getResources().getDisplayMetrics().density),
                    Math.round(800 * activity.getResources().getDisplayMetrics().density));
            var system = (android.widget.RadioButton) text(root, "跟随系统");
            var group = (android.widget.RadioGroup) system.getParent();
            assertEquals(android.widget.RadioGroup.HORIZONTAL, group.getOrientation());
            for (int i = 0; i < group.getChildCount(); i++) {
                var option = (android.widget.RadioButton) group.getChildAt(i);
                var image = option.getCompoundDrawablesRelative()[1];
                assertNotNull(image);
                assertEquals(.86f, image.getBounds().height() / (float) image.getBounds().width(), .02f);
            }
            var dark = (android.widget.RadioButton) text(root, "深色");
            dark.performClick();
            assertEquals(ReleaseAppearance.Mode.DARK, ReleaseAppearance.get(activity));
            assertTrue(dark.isChecked());
            assertFalse(system.isChecked());
        } finally {
            controller.pause().stop().destroy();
        }
    }

    private static void assertGithubLink(ReleaseActivity activity, View root, String title, String path) {
        open(root, title);
        var intent = org.robolectric.Shadows.shadowOf(activity).getNextStartedActivity();
        assertNotNull(title, intent);
        assertEquals(android.content.Intent.ACTION_VIEW, intent.getAction());
        assertEquals("https://github.com/" + path, intent.getDataString());
    }

    @Test public void regionPickerStagesChangesUntilSaved() {
        var controller = Robolectric.buildActivity(ReleaseActivity.class);
        var activity = controller.get();
        prepareRegionSettings(activity);
        controller.setup();
        try {
            var root = activity.getWindow().getDecorView();
            open(root, "高级设置");
            settleMotion();
            var previousDialog = org.robolectric.shadows.ShadowDialog.getLatestDialog();
            assertNull(regionOption(root, "中国大陆"));
            open(root, "推送区域");
            settleMotion();
            assertSame(previousDialog, org.robolectric.shadows.ShadowDialog.getLatestDialog());
            assertEquals("已展开", regionHeader(root).getStateDescription());
            assertNull(text(root, "切换区域后需重新登记设备。"));
            assertNull(text(root, "保存"));
            for (var region : ServiceRegion.Selection.values()) {
                var radio = regionOption(root, region.label);
                assertNotNull(region.label, radio);
                assertEquals(region == ServiceRegion.Selection.CHINA, radio.isChecked());
                checkRegionOptionSemantics(radio);
            }
            var europe = regionOption(root, "欧洲");
            europe.performClick();
            assertEquals(ServiceRegion.Selection.CHINA, ServiceRegion.selection(activity));
            assertNull(text(root, "切换区域后需重新登记设备。"));
            assertNotNull(text(root, "保存"));

            // A timed update and an explicit refresh keep the actual option views and draft.
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(
                    java.time.Duration.ofMillis(1700));
            org.robolectric.util.ReflectionHelpers.callInstanceMethod(activity, "render");
            assertSame(europe, regionOption(root, "欧洲"));
            assertTrue(europe.isChecked());
            assertAdvancedGroups(root);
            assertEquals(ServiceRegion.Selection.CHINA, ServiceRegion.selection(activity));
            text(root, "取消").performClick();
            settleMotion();
            assertNull(regionOption(root, "欧洲"));
            assertEquals("已折叠", regionHeader(root).getStateDescription());

            open(root, "推送区域");
            settleMotion();
            assertTrue(regionOption(root, "中国大陆").isChecked());
            regionOption(root, "海外").performClick();
            regionOption(root, "欧洲").performClick();
            var overseas = regionOption(root, "海外");
            europe = regionOption(root, "欧洲");
            assertFalse(overseas.isChecked());
            assertTrue(europe.isChecked());
            settleMotion();
            checkRegionOptionSemantics(overseas);
            checkRegionOptionSemantics(europe);

            // Choosing the original selection makes the extra actions disappear.
            regionOption(root, "中国大陆").performClick();
            settleMotion();
            assertNull(text(root, "保存"));
            regionOption(root, "欧洲").performClick();
            text(root, "保存").performClick();
            settleMotion();
            assertNull(regionOption(root, "欧洲"));
            assertEquals(ServiceRegion.Selection.EUROPE, ServiceRegion.selection(activity));
            assertTrue(regionHeader(root).getContentDescription().toString().contains("欧洲"));
            open(root, "推送区域");
            settleMotion();
            assertTrue(regionOption(root, "欧洲").isChecked());
            open(root, "推送区域");
            settleMotion();
        } finally {
            controller.pause().stop().destroy();
        }
    }

    @Test public void regionPickerDropsDraftOnCollapseOrPageExit() {
        var controller = Robolectric.buildActivity(ReleaseActivity.class);
        var activity = controller.get();
        prepareRegionSettings(activity);
        controller.setup();
        try {
            var root = activity.getWindow().getDecorView();
            open(root, "高级设置");
            settleMotion();
            open(root, "推送区域");
            settleMotion();
            regionOption(root, "欧洲").performClick();
            open(root, "推送区域");
            settleMotion();
            assertNull(regionOption(root, "欧洲"));
            assertEquals(ServiceRegion.Selection.CHINA, ServiceRegion.selection(activity));
            open(root, "推送区域");
            settleMotion();
            assertTrue(regionOption(root, "中国大陆").isChecked());
            regionOption(root, "海外").performClick();
            activity.onBackPressed();
            settleMotion();
            open(root, "高级设置");
            settleMotion();
            assertNull(regionOption(root, "海外"));
            open(root, "推送区域");
            settleMotion();
            assertTrue(regionOption(root, "中国大陆").isChecked());
            regionOption(root, "欧洲").performClick();
            org.robolectric.util.ReflectionHelpers.callInstanceMethod(activity, "switchTab",
                    org.robolectric.util.ReflectionHelpers.ClassParameter.from(int.class, 0));
            settleMotion();
            open(root, "设置");
            settleMotion();
            open(root, "高级设置");
            settleMotion();
            assertNull(regionOption(root, "欧洲"));
            open(root, "推送区域");
            settleMotion();
            assertTrue(regionOption(root, "中国大陆").isChecked());
            assertEquals(ServiceRegion.Selection.CHINA, ServiceRegion.selection(activity));
            open(root, "推送区域");
            settleMotion();
        } finally {
            controller.pause().stop().destroy();
        }
    }

    @Test public void regionPickerRetainsDraftAfterEnrollmentConflictAndRetries() {
        var controller = Robolectric.buildActivity(ReleaseActivity.class);
        var activity = controller.get();
        prepareRegionSettings(activity);
        var running = org.robolectric.util.ReflectionHelpers
                .<java.util.concurrent.atomic.AtomicBoolean>getStaticField(ReleaseSetup.class, "running");
        controller.setup();
        try {
            var root = activity.getWindow().getDecorView();
            open(root, "高级设置");
            settleMotion();
            open(root, "推送区域");
            settleMotion();
            var europe = regionOption(root, "欧洲");
            europe.performClick();
            running.set(true);
            text(root, "保存").performClick();
            settleMotion();
            assertNotNull(text(root, "正在登记设备，请稍后再试"));
            assertSame(europe, regionOption(root, "欧洲"));
            assertTrue(europe.isChecked());
            assertEquals(ServiceRegion.Selection.CHINA, ServiceRegion.selection(activity));
            org.robolectric.util.ReflectionHelpers.callInstanceMethod(activity, "render");
            assertNotNull(text(root, "正在登记设备，请稍后再试"));
            assertSame(europe, regionOption(root, "欧洲"));
            running.set(false);
            text(root, "保存").performClick();
            settleMotion();
            assertEquals(ServiceRegion.Selection.EUROPE, ServiceRegion.selection(activity));
            assertNull(regionOption(root, "欧洲"));
        } finally {
            running.set(false);
            controller.pause().stop().destroy();
        }
    }

    @Test @Config(qualifiers = "w320dp-h568dp-night")
    public void regionPickerUsesParentScrollAndComfortableTargetsInSmallDarkLayout() {
        org.robolectric.RuntimeEnvironment.setFontScale(1.6f);
        var controller = Robolectric.buildActivity(ReleaseActivity.class);
        var activity = controller.get();
        prepareRegionSettings(activity);
        controller.setup();
        try {
            var root = activity.getWindow().getDecorView();
            open(root, "高级设置");
            settleMotion();
            open(root, "推送区域");
            settleMotion();
            var europe = regionOption(root, "欧洲");
            europe.performClick();
            settleMotion();
            int width = Math.round(320 * activity.getResources().getDisplayMetrics().density);
            int height = Math.round(568 * activity.getResources().getDisplayMetrics().density);
            root.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
            root.layout(0, 0, width, height);
            assertTrue(android.graphics.Color.luminance(activity.getColor(R.color.opush_ground_soft)) < .03);
            assertEquals(activity.getColor(R.color.opush_ink), europe.getCurrentTextColor());
            for (var choice : ServiceRegion.Selection.values()) {
                var row = regionOption(root, choice.label);
                assertNotNull(row);
                assertTrue(row.getMeasuredHeight() >= Math.round(48 * activity.getResources().getDisplayMetrics().density));
                assertTrue(row.getMeasuredWidth() >= Math.round(48 * activity.getResources().getDisplayMetrics().density));
                checkRegionOptionSemantics(row);
            }
            var scroll = org.robolectric.util.ReflectionHelpers
                    .<android.widget.ScrollView>getField(activity, "scroll");
            var save = text(root, "保存");
            assertNotNull(save);
            assertTrue(save.getMeasuredHeight() > 0);
            var parent = save.getParent();
            while (parent != null && parent != scroll) parent = parent.getParent();
            assertSame(scroll, parent);
            var group = (android.widget.RadioGroup) europe.getParent();
            var viewport = (android.widget.HorizontalScrollView) group.getParent();
            assertTrue(group.getMeasuredWidth() > viewport.getMeasuredWidth());
            assertTrue(viewport.canScrollHorizontally(1));
            viewport.scrollTo(group.getMeasuredWidth(), 0);
            int offset = viewport.getScrollX();
            assertTrue(offset > 0);
            org.robolectric.util.ReflectionHelpers.callInstanceMethod(activity, "render");
            assertSame(europe, regionOption(root, "欧洲"));
            assertEquals(offset, viewport.getScrollX());
        } finally {
            controller.pause().stop().destroy();
            org.robolectric.RuntimeEnvironment.setFontScale(1f);
        }
    }

    @Test @Config(qualifiers = "w450dp-h800dp-notnight")
    public void regionPickerPlacesFourLocalIconsInOneRowAtNormalWidth() {
        var controller = Robolectric.buildActivity(ReleaseActivity.class);
        var activity = controller.get();
        prepareRegionSettings(activity);
        controller.setup();
        try {
            var root = activity.getWindow().getDecorView();
            open(root, "高级设置");
            settleMotion();
            open(root, "推送区域");
            settleMotion();
            int width = Math.round(450 * activity.getResources().getDisplayMetrics().density);
            int height = Math.round(800 * activity.getResources().getDisplayMetrics().density);
            root.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
            root.layout(0, 0, width, height);
            assertEquals(R.drawable.ic_region_automatic, ReleaseSettings.regionIcon(ServiceRegion.Selection.AUTOMATIC));
            assertEquals(R.drawable.ic_region_china, ReleaseSettings.regionIcon(ServiceRegion.Selection.CHINA));
            assertEquals(R.drawable.ic_region_overseas, ReleaseSettings.regionIcon(ServiceRegion.Selection.OVERSEAS));
            assertEquals(R.drawable.ic_region_europe, ReleaseSettings.regionIcon(ServiceRegion.Selection.EUROPE));
            var first = regionOption(root, "自动");
            var group = (android.widget.RadioGroup) first.getParent();
            var viewport = (android.widget.HorizontalScrollView) group.getParent();
            assertEquals(4, group.getChildCount());
            assertFalse(viewport.canScrollHorizontally(1));
            int previousRight = -1;
            for (var region : ServiceRegion.Selection.values()) {
                var row = regionOption(root, region.label);
                checkRegionOptionSemantics(row);
                assertSame(group, row.getParent());
                assertEquals(first.getTop(), row.getTop());
                assertTrue(row.getLeft() > previousRight);
                assertTrue(Math.abs(first.getWidth() - row.getWidth()) <= 1);
                previousRight = row.getRight();
            }
            assertTrue(previousRight <= viewport.getWidth());
        } finally {
            controller.pause().stop().destroy();
        }
    }

    @Test public void regionMotionReversesWithoutRecreatingOptionsAndDoesNotReplayOnRefresh() throws Exception {
        var animator = android.animation.ValueAnimator.class;
        var getScale = animator.getDeclaredMethod("getDurationScale");
        var setScale = animator.getDeclaredMethod("setDurationScale", float.class);
        getScale.setAccessible(true);
        setScale.setAccessible(true);
        float originalScale = (float) getScale.invoke(null);
        boolean originalPaused = org.robolectric.shadows.ShadowChoreographer.isPaused();
        var originalFrameDelay = org.robolectric.shadows.ShadowChoreographer.getFrameDelay();
        var controller = Robolectric.buildActivity(ReleaseActivity.class);
        var activity = controller.get();
        prepareRegionSettings(activity);
        controller.setup();
        try {
            var root = activity.getWindow().getDecorView();
            open(root, "高级设置");
            settleMotion();
            var settings = org.robolectric.util.ReflectionHelpers.<ReleaseSettings>getField(activity, "settings");
            View body = org.robolectric.util.ReflectionHelpers.getField(settings, "regionBody");
            View footer = org.robolectric.util.ReflectionHelpers.getField(settings, "regionFooter");
            View arrow = org.robolectric.util.ReflectionHelpers.getField(settings, "regionChevron");
            var looper = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper());
            int width = Math.round(450 * activity.getResources().getDisplayMetrics().density);
            int height = Math.round(800 * activity.getResources().getDisplayMetrics().density);
            layoutRoot(root, width, height);
            android.provider.Settings.Global.putFloat(activity.getContentResolver(),
                    android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f);
            org.robolectric.shadows.ShadowChoreographer.setPaused(true);
            org.robolectric.shadows.ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(16));
            setScale.invoke(null, 1f);
            assertEquals(View.GONE, body.getVisibility());
            assertEquals(0f, arrow.getRotation(), .01f);
            open(root, "推送区域");
            var europe = regionOption(root, "欧洲");
            assertNotNull(europe);
            looper.idleFor(java.time.Duration.ofMillis(80));
            layoutRoot(root, width, height);
            float opening = arrow.getRotation();
            int partialHeight = body.getMeasuredHeight();
            assertTrue("arrow is in motion: " + opening, opening > 0 && opening < 180);
            assertTrue(partialHeight > 0);
            org.robolectric.util.ReflectionHelpers.callInstanceMethod(activity, "render");
            assertSame(body, org.robolectric.util.ReflectionHelpers.getField(settings, "regionBody"));
            assertSame(europe, regionOption(root, "欧洲"));
            assertEquals(opening, arrow.getRotation(), .01f);
            open(root, "推送区域");
            assertEquals(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS,
                    body.getImportantForAccessibility());
            assertEquals(opening, arrow.getRotation(), .01f);
            var reverse = org.robolectric.util.ReflectionHelpers
                    .<android.animation.ValueAnimator>getField(body, "animator");
            assertNotNull(reverse);
            reverse.setCurrentPlayTime(reverse.getDuration() / 2);
            float closing = arrow.getRotation();
            assertTrue("reverse from " + opening + " to " + closing, closing < opening && closing > 0);
            open(root, "推送区域");
            endRegionAnimator(body);
            layoutRoot(root, width, height);
            assertEquals(180f, arrow.getRotation(), .01f);
            assertTrue(body.getMeasuredHeight() > partialHeight);
            assertSame(europe, regionOption(root, "欧洲"));
            assertEquals(View.GONE, footer.getVisibility());

            europe.performClick();
            assertEquals(View.VISIBLE, footer.getVisibility());
            var actionMotion = org.robolectric.util.ReflectionHelpers
                    .<android.animation.ValueAnimator>getField(footer, "animator");
            assertNotNull(actionMotion);
            actionMotion.setCurrentPlayTime(actionMotion.getDuration() / 2);
            layoutRoot(root, width, height);
            int partialFooter = footer.getMeasuredHeight();
            assertTrue(partialFooter > 0);
            var save = text(root, "保存");
            regionOption(root, "海外").performClick();
            assertSame(save, text(root, "保存"));
            endRegionAnimator(footer);
            endRegionAnimator(regionOption(root, "海外"));
            endRegionAnimator(europe);
            layoutRoot(root, width, height);
            assertTrue(footer.getMeasuredHeight() >= partialFooter);
            checkRegionOptionSemantics(regionOption(root, "海外"));
            checkRegionOptionSemantics(europe);
            regionOption(root, "中国大陆").performClick();
            var hideActions = org.robolectric.util.ReflectionHelpers
                    .<android.animation.ValueAnimator>getField(footer, "animator");
            assertNotNull(hideActions);
            hideActions.setCurrentPlayTime(hideActions.getDuration() / 3);
            assertEquals(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS,
                    footer.getImportantForAccessibility());
            europe.performClick();
            endRegionAnimator(footer);
            assertSame(save, text(root, "保存"));
            assertTrue(europe.isChecked());
            assertEquals(ServiceRegion.Selection.CHINA, ServiceRegion.selection(activity));
            text(root, "取消").performClick();
            endRegionAnimator(body);
            assertEquals(View.GONE, body.getVisibility());
            assertEquals(0f, arrow.getRotation(), .01f);
            org.robolectric.util.ReflectionHelpers.callInstanceMethod(activity, "render");
            assertSame(body, org.robolectric.util.ReflectionHelpers.getField(settings, "regionBody"));
            open(root, "推送区域");
            endRegionAnimator(body);
            assertSame(europe, regionOption(root, "欧洲"));
            assertTrue(regionOption(root, "中国大陆").isChecked());
            assertEquals(View.GONE, footer.getVisibility());
            open(root, "推送区域");
            activity.onBackPressed();
            settleMotion();
            assertNull(regionOption(root, "欧洲"));
            assertNull(org.robolectric.util.ReflectionHelpers.getField(settings, "regionBody"));
        } finally {
            controller.pause().stop().destroy();
            setScale.invoke(null, originalScale);
            org.robolectric.shadows.ShadowChoreographer.setPaused(originalPaused);
            org.robolectric.shadows.ShadowChoreographer.setFrameDelay(originalFrameDelay);
        }
    }

    @Test public void regionMotionSnapsToFinalStateWhenSystemAnimationsAreDisabled() {
        var controller = Robolectric.buildActivity(ReleaseActivity.class);
        var activity = controller.get();
        prepareRegionSettings(activity);
        android.provider.Settings.Global.putFloat(activity.getContentResolver(),
                android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 0f);
        controller.setup();
        try {
            var root = activity.getWindow().getDecorView();
            open(root, "高级设置");
            var settings = org.robolectric.util.ReflectionHelpers.<ReleaseSettings>getField(activity, "settings");
            View body = org.robolectric.util.ReflectionHelpers.getField(settings, "regionBody");
            View footer = org.robolectric.util.ReflectionHelpers.getField(settings, "regionFooter");
            View arrow = org.robolectric.util.ReflectionHelpers.getField(settings, "regionChevron");
            open(root, "推送区域");
            assertEquals(180f, arrow.getRotation(), .01f);
            assertEquals(View.VISIBLE, body.getVisibility());
            var europe = regionOption(root, "欧洲");
            europe.performClick();
            assertEquals(View.VISIBLE, footer.getVisibility());
            checkRegionOptionSemantics(europe);
            checkRegionOptionSemantics(regionOption(root, "中国大陆"));
            regionOption(root, "中国大陆").performClick();
            assertEquals(View.GONE, footer.getVisibility());
            open(root, "推送区域");
            assertEquals(0f, arrow.getRotation(), .01f);
            assertEquals(View.GONE, body.getVisibility());
            assertEquals(ServiceRegion.Selection.CHINA, ServiceRegion.selection(activity));
        } finally {
            android.provider.Settings.Global.putFloat(activity.getContentResolver(),
                    android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f);
            controller.pause().stop().destroy();
        }
    }

    private static void endRegionAnimator(View view) {
        var animator = org.robolectric.util.ReflectionHelpers
                .<android.animation.ValueAnimator>getField(view, "animator");
        if (animator != null) animator.end();
    }

    private static void layoutRoot(View root, int width, int height) {
        root.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, width, height);
    }

    private static void prepareRegionSettings(ReleaseActivity activity) {
        activity.getPreferences(0).edit().putInt("release_console_tab", 3).commit();
        activity.getSharedPreferences("enrollment_state", 0).edit()
                .putString("region_selection", "CN").putString("service_region", "CN").commit();
    }

    private static android.widget.RadioButton regionOption(View root, String label) {
        return (android.widget.RadioButton) find(root, view ->
                view instanceof android.widget.RadioButton radio && label.contentEquals(radio.getText()));
    }

    private static View regionHeader(View root) {
        return find(root, view -> view.isClickable() && view.getContentDescription() != null
                && view.getContentDescription().toString().startsWith("推送区域，"));
    }

    private static void checkRegionOptionSemantics(android.widget.RadioButton radio) {
        assertNull(radio.getButtonDrawable());
        var group = (android.widget.RadioGroup) radio.getParent();
        assertEquals(android.widget.RadioGroup.HORIZONTAL, group.getOrientation());
        assertTrue(group.getParent() instanceof android.widget.HorizontalScrollView);
        assertTrue(radio.getMinHeight() >= Math.round(48 * radio.getResources().getDisplayMetrics().density));
        assertTrue(radio.isFocusable());
        var icon = radio.getCompoundDrawablesRelative()[1];
        assertNotNull(icon);
        assertEquals(Math.round(42 * radio.getResources().getDisplayMetrics().density), icon.getBounds().width());
        assertEquals(Math.round(28 * radio.getResources().getDisplayMetrics().density), icon.getBounds().height());
        var fill = (android.graphics.drawable.LayerDrawable)
                ((android.graphics.drawable.RippleDrawable) radio.getBackground()).getDrawable(0);
        assertEquals(radio.isChecked() ? 255 : 0, fill.getDrawable(1).getAlpha());
        var info = radio.createAccessibilityNodeInfo();
        assertTrue(info.isCheckable());
        assertEquals(radio.isChecked(), info.isChecked());
        assertEquals("android.widget.RadioButton", radio.getAccessibilityClassName());
        info.recycle();
    }

    @Test public void homeServiceSwitchControlsServiceState() {
        var controller = Robolectric.buildActivity(ReleaseActivity.class);
        var activity = controller.get();
        activity.getPreferences(0).edit().putInt("release_console_tab", 3).commit();
        activity.getSharedPreferences(ReleaseServiceController.STATE, 0).edit()
                .putBoolean("enabled", true).commit();
        controller.setup();
        try {
            var root = activity.getWindow().getDecorView();
            var toggle = toggle(root, "推送服务");
            assertNotNull(toggle);
            assertTrue(toggle.isChecked());

            toggle.performClick();

            assertFalse(activity.getSharedPreferences(ReleaseServiceController.STATE, 0)
                    .getBoolean("enabled", true));
            assertFalse(((CompoundButton) toggle(root, "推送服务")).isChecked());
        } finally {
            controller.pause().stop().destroy();
        }
    }

    @Test public void recreatingPreservesSubpageAndItsBackDestination() {
        var controller = Robolectric.buildActivity(ReleaseActivity.class);
        controller.get().getPreferences(0).edit().putInt("release_console_tab", 3).commit();
        controller.setup();
        try {
            open(controller.get().getWindow().getDecorView(), "通知图标", "图标库");
            controller.recreate();
            var activity = controller.get();
            var root = activity.getWindow().getDecorView();
            assertNotNull(text(root, "下载线路"));
            open(root, "返回");
            assertNotNull(text(root, "预览其他应用"));
            assertNotNull(text(root, "推送通知预览"));
            assertNull(text(root, "下载线路"));
            activity.onBackPressed();
            assertNotNull(text(root, "设备与权限"));
        } finally {
            controller.pause().stop().destroy();
        }
    }

    static void open(View root, String... destinations) {
        for (String destination : destinations) {
            var target = find(root, view -> {
                var name = view.getContentDescription();
                return view.isClickable() && name != null
                        && (destination.contentEquals(name) || name.toString().startsWith(destination + "，"));
            });
            assertNotNull(destination, target);
            assertTrue(target.performClick());
        }
    }

    static void settleMotion() {
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(
                java.time.Duration.ofMillis(ReleaseUi.MOTION_PAGE_MS + 120L));
    }

    static CharSequence displayedText(View view) {
        if (view instanceof org.tiqian.android.view.CjkTextView body) return body.getContent().getContent().getText();
        return view instanceof TextView text ? text.getText() : "";
    }

    private static View text(View root, String value) {
        return find(root, view -> value.contentEquals(displayedText(view)));
    }

    private static CompoundButton toggle(View root, String value) {
        var view = find(root, candidate -> candidate instanceof CompoundButton
                && candidate.getContentDescription() != null
                && candidate.getContentDescription().toString().startsWith(value + "，"));
        return (CompoundButton) view;
    }

    static int count(View view, String value) {
        int total = value.contentEquals(displayedText(view)) ? 1 : 0;
        if (view instanceof ViewGroup group) {
            for (int index = 0; index < group.getChildCount(); index++)
                total += count(group.getChildAt(index), value);
        }
        return total;
    }

    private static View find(View view, Predicate<View> matches) {
        if (view.getVisibility() != View.VISIBLE) return null;
        if (matches.test(view)) return view;
        if (view instanceof ViewGroup group) {
            for (int index = 0; index < group.getChildCount(); index++) {
                var result = find(group.getChildAt(index), matches);
                if (result != null) return result;
            }
        }
        return null;
    }
}
