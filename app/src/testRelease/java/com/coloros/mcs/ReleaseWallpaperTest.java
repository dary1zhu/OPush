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
            org.robolectric.util.ReflectionHelpers.setField(wallpaper, "wallpaper", photo);
            wallpaper.addCard(host);
            var card = (android.widget.LinearLayout) host.getChildAt(0);
            var preview = (android.widget.ImageView) card.getChildAt(2);
            assertEquals(ui.dp(160), preview.getLayoutParams().height);
            assertNull(preview.getBackground());
            assertNull(preview.getForeground());
            preview.layout(0, 0, 320, 160);
            assertVisibleBounds(preview, 142, 0, 178, 160);
            preview.setImageBitmap(Bitmap.createBitmap(1600, 360, Bitmap.Config.ARGB_8888));
            preview.layout(0, 0, 320, 160);
            assertVisibleBounds(preview, 0, 44, 320, 116);
        }
    }

    private static void assertVisibleBounds(android.widget.ImageView preview,
            int left, int top, int right, int bottom) {
        var bounds = new android.graphics.RectF(preview.getDrawable().getBounds());
        preview.getImageMatrix().mapRect(bounds);
        assertTrue(preview.getClipToOutline());
        var outline = new android.graphics.Outline();
        preview.getOutlineProvider().getOutline(preview, outline);
        var clip = new android.graphics.Rect();
        assertTrue(outline.getRect(clip));
        assertEquals(new android.graphics.Rect(left, top, right, bottom), clip);
        assertTrue(outline.getRadius() > 0);
        assertEquals(left, bounds.left, .01f);
        assertEquals(top, bounds.top, .01f);
        assertEquals(right, bounds.right, .01f);
        assertEquals(bottom, bounds.bottom, .01f);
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
