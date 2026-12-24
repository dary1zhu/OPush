package com.coloros.mcs;

import static org.junit.Assert.*;
import android.graphics.Bitmap;
import android.graphics.Color;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 32)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ReleaseWallpaperTest {
    @Test public void previewShowsTheWholeWallpaperAtItsOriginalAspectRatio() {
        try (var controller = org.robolectric.Robolectric.buildActivity(android.app.Activity.class).setup()) {
            var activity = controller.get();
            var ui = new ReleaseUi(activity);
            var host = ui.vertical();
            var wallpaper = new ReleaseWallpaperController(activity, ui,
                    new android.widget.FrameLayout(activity), () -> true, () -> {});
            var photo = Bitmap.createBitmap(360, 1600, Bitmap.Config.ARGB_8888);
            photo.eraseColor(Color.RED);
            org.robolectric.util.ReflectionHelpers.setField(wallpaper, "wallpaper", photo);
            wallpaper.addCard(host);
            var card = (android.widget.LinearLayout) host.getChildAt(0);
            var preview = (android.widget.ImageView) card.getChildAt(2);
            assertEquals(ui.dp(160), preview.getLayoutParams().height);
            assertNull(preview.getBackground());
            assertNull(preview.getForeground());

            Bitmap portrait = renderPreview(preview, 320, 160);
            assertVisibleBounds(preview, 142, 0, 178, 160);
            assertEquals(Color.RED, portrait.getPixel(160, 80));
            assertEquals(0, Color.alpha(portrait.getPixel(4, 80)));
            assertEquals(0, Color.alpha(portrait.getPixel(142, 0)));
            portrait.recycle();

            var landscapeSource = Bitmap.createBitmap(1600, 360, Bitmap.Config.ARGB_8888);
            landscapeSource.eraseColor(0x8000ff00);
            preview.setImageBitmap(landscapeSource);
            Bitmap landscape = renderPreview(preview, 320, 160);
            assertVisibleBounds(preview, 0, 44, 320, 116);
            assertEquals(128, Color.alpha(landscape.getPixel(160, 80)));
            assertEquals(255, Color.green(landscape.getPixel(160, 80)));
            assertEquals(0, Color.alpha(landscape.getPixel(160, 4)));
            assertEquals(0, Color.alpha(landscape.getPixel(0, 44)));
            landscape.recycle();
        }
    }

    private static Bitmap renderPreview(android.widget.ImageView preview, int width, int height) {
        preview.measure(android.view.View.MeasureSpec.makeMeasureSpec(width, android.view.View.MeasureSpec.EXACTLY),
                android.view.View.MeasureSpec.makeMeasureSpec(height, android.view.View.MeasureSpec.EXACTLY));
        preview.layout(0, 0, width, height);
        var pixels = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        preview.draw(new android.graphics.Canvas(pixels));
        return pixels;
    }

    private static void assertVisibleBounds(android.widget.ImageView preview,
            int left, int top, int right, int bottom) {
        var bounds = new android.graphics.RectF(preview.getDrawable().getBounds());
        preview.getImageMatrix().mapRect(bounds);
        assertFalse("Preview must not depend on a potentially stale hardware outline",
                preview.getClipToOutline());
        assertEquals(left, bounds.left, .01f);
        assertEquals(top, bounds.top, .01f);
        assertEquals(right, bounds.right, .01f);
        assertEquals(bottom, bounds.bottom, .01f);
    }

    @Test public void pickerResultRendersPixelsAndCancelApplyReloadAndClearPreserveExpectedState() throws Exception {
        var context = RuntimeEnvironment.getApplication();
        ReleaseWallpaper.clear(context);
        java.io.File image = java.io.File.createTempFile("wallpaper-preview-test-", ".png", context.getCacheDir());
        java.io.File invalid = java.io.File.createTempFile("wallpaper-preview-invalid-", ".png", context.getCacheDir());
        try {
            var photo = Bitmap.createBitmap(640, 960, Bitmap.Config.ARGB_8888);
            photo.eraseColor(Color.RED);
            try (var out = new java.io.FileOutputStream(image)) {
                assertTrue(photo.compress(Bitmap.CompressFormat.PNG, 100, out));
            }
            photo.recycle();
            try (var out = new java.io.FileOutputStream(invalid)) { out.write(new byte[]{1, 2, 3}); }
            var first = org.robolectric.Robolectric.buildActivity(ReleaseActivity.class);
            var activity = first.get();
            activity.getPreferences(0).edit().putInt("release_console_tab", 3).commit();
            first.setup();
            try {
                var root = activity.getWindow().getDecorView();
                ReleaseSettingsLayoutTest.open(root, "外观");
                ReleaseSettingsLayoutTest.settleMotion();
                await(() -> text(root, "当前使用默认背景") != null);
                text(root, "选择照片").performClick();
                var started = org.robolectric.Shadows.shadowOf(activity).getNextStartedActivityForResult();
                assertNotNull(started);
                assertEquals(ReleaseWallpaperController.REQUEST_PICK, started.requestCode);
                assertEquals(android.content.Intent.ACTION_OPEN_DOCUMENT, started.intent.getAction());
                activity.onActivityResult(ReleaseWallpaperController.REQUEST_PICK,
                        android.app.Activity.RESULT_CANCELED, null);
                assertNull(ReleaseWallpaper.load(context));

                selectFile(activity, image);
                var dialog = awaitDialog("壁纸预览");
                var decor = dialog.getWindow().getDecorView();
                assertRedPreview(insidePreview(decor));
                text(decor, "取消").performClick();
                await(() -> !dialog.isShowing());
                assertNull(ReleaseWallpaper.load(context));
                assertNotNull(text(root, "当前使用默认背景"));

                selectFile(activity, image);
                var applyDialog = awaitDialog("壁纸预览");
                var applyRoot = applyDialog.getWindow().getDecorView();
                assertRedPreview(insidePreview(applyRoot));
                text(applyRoot, "应用壁纸").performClick();
                await(() -> text(root, "更换壁纸") != null && insidePreview(root) != null);
                assertRedPreview(insidePreview(root));
                assertNotNull(ReleaseWallpaper.load(context));
                var wallpaper = org.robolectric.util.ReflectionHelpers
                        .<ReleaseWallpaperController>getField(activity, "wallpaper");
                var layer = org.robolectric.util.ReflectionHelpers
                        .<android.widget.FrameLayout>getField(wallpaper, "layer");
                assertNotNull(layer);
                var background = (android.widget.ImageView) layer.getChildAt(0);
                assertEquals(android.widget.ImageView.ScaleType.CENTER_CROP, background.getScaleType());
                assertEquals(164, Color.alpha(((android.graphics.drawable.ColorDrawable) layer.getForeground()).getColor()));

                selectFile(activity, invalid);
                var error = awaitDialog("自定义壁纸");
                assertNotNull(text(error.getWindow().getDecorView(), "无法读取这张照片，请选择其他照片。"));
                text(error.getWindow().getDecorView(), "返回外观").performClick();
                await(() -> !error.isShowing());
                assertRedPreview(insidePreview(root));
                assertNotNull(ReleaseWallpaper.load(context));
            } finally {
                first.pause().stop().destroy();
            }

            var reopened = org.robolectric.Robolectric.buildActivity(ReleaseActivity.class);
            var second = reopened.get();
            second.getPreferences(0).edit().putInt("release_console_tab", 3).commit();
            reopened.setup();
            try {
                var root = second.getWindow().getDecorView();
                ReleaseSettingsLayoutTest.open(root, "外观");
                ReleaseSettingsLayoutTest.settleMotion();
                await(() -> text(root, "更换壁纸") != null && insidePreview(root) != null);
                assertRedPreview(insidePreview(root));
                text(root, "恢复默认").performClick();
                await(() -> text(root, "当前使用默认背景") != null);
                assertNull(insidePreview(root));
                assertNull(ReleaseWallpaper.load(context));
                var wallpaper = org.robolectric.util.ReflectionHelpers
                        .<ReleaseWallpaperController>getField(second, "wallpaper");
                assertNull(org.robolectric.util.ReflectionHelpers.getField(wallpaper, "layer"));
            } finally {
                reopened.pause().stop().destroy();
            }
        } finally {
            ReleaseWallpaper.clear(context);
            java.nio.file.Files.deleteIfExists(image.toPath());
            java.nio.file.Files.deleteIfExists(invalid.toPath());
        }
    }

    @Test public void unreadableSavedWallpaperIsNotReportedAsDefaultAndCanBeCleared() throws Exception {
        var context = RuntimeEnvironment.getApplication();
        var saved = new java.io.File(context.getNoBackupFilesDir(), "console-wallpaper.webp");
        java.nio.file.Files.write(saved.toPath(), new byte[]{1, 2, 3});
        var controller = org.robolectric.Robolectric.buildActivity(ReleaseActivity.class);
        var activity = controller.get();
        activity.getPreferences(0).edit().putInt("release_console_tab", 3).commit();
        controller.setup();
        try {
            var root = activity.getWindow().getDecorView();
            ReleaseSettingsLayoutTest.open(root, "外观");
            ReleaseSettingsLayoutTest.settleMotion();
            await(() -> text(root, "无法读取已保存的壁纸") != null);
            assertNull(text(root, "当前使用默认背景"));
            assertNull(insidePreview(root));
            assertTrue(saved.isFile());
            text(root, "恢复默认").performClick();
            await(() -> text(root, "当前使用默认背景") != null);
            assertFalse(saved.exists());
        } finally {
            controller.pause().stop().destroy();
            ReleaseWallpaper.clear(context);
        }
    }

    private static void selectFile(ReleaseActivity activity, java.io.File file) {
        activity.onActivityResult(ReleaseWallpaperController.REQUEST_PICK, android.app.Activity.RESULT_OK,
                new android.content.Intent().setData(android.net.Uri.fromFile(file)));
    }

    private static void assertRedPreview(android.widget.ImageView preview) {
        assertNotNull(preview);
        var bitmap = renderPreview(preview, 320, 160);
        int pixel = bitmap.getPixel(160, 80);
        assertTrue("Rendered wallpaper color " + Integer.toHexString(pixel),
                Color.red(pixel) > 200 && Color.green(pixel) < 40 && Color.blue(pixel) < 40);
        assertEquals(255, Color.alpha(pixel));
        assertEquals(0, Color.alpha(bitmap.getPixel(4, 80)));
        bitmap.recycle();
    }

    private static android.widget.ImageView insidePreview(android.view.View root) {
        if (root.getVisibility() != android.view.View.VISIBLE) return null;
        if (root instanceof android.widget.ImageView image
                && image.getScaleType() == android.widget.ImageView.ScaleType.CENTER_INSIDE
                && image.getDrawable() instanceof android.graphics.drawable.BitmapDrawable) return image;
        if (root instanceof android.view.ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                var child = insidePreview(group.getChildAt(i));
                if (child != null) return child;
            }
        }
        return null;
    }

    private static android.view.View text(android.view.View root, String label) {
        if (root.getVisibility() != android.view.View.VISIBLE) return null;
        if (label.contentEquals(ReleaseSettingsLayoutTest.displayedText(root))) return root;
        if (root instanceof android.view.ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                var child = text(group.getChildAt(i), label);
                if (child != null) return child;
            }
        }
        return null;
    }

    private static android.app.Dialog awaitDialog(String label) throws Exception {
        await(() -> {
            var dialog = org.robolectric.shadows.ShadowDialog.getLatestDialog();
            return dialog != null && dialog.isShowing() && text(dialog.getWindow().getDecorView(), label) != null;
        });
        return org.robolectric.shadows.ShadowDialog.getLatestDialog();
    }

    private static void await(java.util.function.BooleanSupplier condition) throws Exception {
        long deadline = System.nanoTime() + java.time.Duration.ofSeconds(5).toNanos();
        while (System.nanoTime() < deadline) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            if (condition.getAsBoolean()) return;
            Thread.sleep(20);
        }
        fail("Wallpaper operation did not reach expected UI state");
    }

    @Test public void appliedWallpaperSurvivesReloadAndCanBeReplacedOrCleared() throws Exception {
        var context = RuntimeEnvironment.getApplication();
        assertNull(ReleaseWallpaper.load(context));
        var original = Bitmap.createBitmap(32, 24, Bitmap.Config.ARGB_8888);
        original.eraseColor(Color.BLUE);
        ReleaseWallpaper.save(context, original);
        assertEquals(32, ReleaseWallpaper.load(context).getWidth());

        var invalid = Bitmap.createBitmap(20, 12, Bitmap.Config.ARGB_8888);
        invalid.recycle();
        assertThrows(IllegalStateException.class, () -> ReleaseWallpaper.save(context, invalid));
        assertEquals(32, ReleaseWallpaper.load(context).getWidth());

        var replacement = Bitmap.createBitmap(20, 12, Bitmap.Config.ARGB_8888);
        replacement.eraseColor(Color.GREEN);
        ReleaseWallpaper.save(context, replacement);
        assertEquals(20, ReleaseWallpaper.load(context).getWidth());
        ReleaseWallpaper.clear(context);
        assertNull(ReleaseWallpaper.load(context));
    }
}
