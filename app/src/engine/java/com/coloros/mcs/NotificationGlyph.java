package com.coloros.mcs;

import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;

/** A notification mask, never a launcher/adaptive icon. */
final class NotificationGlyph {
    record Result(Bitmap bitmap, String source, Integer color) {}
    private static final String[] NAMES = {"ic_notification", "ic_stat_notification", "ic_stat_notify",
            "notification_icon", "notification_small_icon", "ic_notify", "notify_icon", "icon_notification",
            "ic_stat_push", "ic_push", "ic_push_notification", "push_notification_icon"};

    static Result resolve(Context context, String app) {
        return resolve(context, app, NotificationIconCatalog::find);
    }

    static Result resolve(Context context, String app,
            java.util.function.Function<String, NotificationIconCatalog.Icon> catalog) {
        var mode = NotificationIconCatalog.mode(context);
        if (mode == NotificationIconCatalog.Mode.ORIGINAL)
            return new Result(null, "disabled", null);
        if (mode == NotificationIconCatalog.Mode.APPLICATION) {
            var icon = application(context, app);
            return icon == null ? new Result(null, "application_missing", null)
                    : new Result(draw(icon.loadDrawable(context)), "application_notification", null);
        }
        var rule = catalog.apply(app);
        if (rule == null || rule.bitmap() == null) return new Result(null, "catalog_miss", null);
        Integer color = NotificationIconCatalog.colorizeEnabled(context) ? rule.color() : null;
        return new Result(color == null ? rule.bitmap() : tint(rule.bitmap(), color), "anip", color);
    }

    static android.graphics.drawable.Icon original(Context context, String app) {
        var icon = application(context, app);
        if (icon != null) return icon;
        try {
            Drawable launcher = context.getPackageManager().getApplicationIcon(app);
            if (launcher instanceof AdaptiveIconDrawable adaptive) {
                Drawable monochrome = Build.VERSION.SDK_INT >= 33 ? adaptive.getMonochrome() : null;
                launcher = monochrome != null ? monochrome : adaptive.getForeground();
            }
            Bitmap silhouette = launcherMask(draw(launcher));
            if (silhouette != null) return android.graphics.drawable.Icon.createWithBitmap(silhouette);
        } catch (PackageManager.NameNotFoundException | RuntimeException unavailable) {
            // Installed apps without a usable icon retain the system fallback.
        }
        return android.graphics.drawable.Icon.createWithResource("android", android.R.drawable.stat_notify_chat);
    }

    /** Produce a white small-icon silhouette, never an opaque launcher tile. */
    static Bitmap launcherMask(Bitmap source) {
        int width = source.getWidth(), height = source.getHeight();
        int[] pixels = new int[width * height];
        source.getPixels(pixels, 0, width, 0, 0, width, height);
        int[] edges = {width / 2 + width * (height / 8), width / 2 + width * (height * 7 / 8),
                width / 8 + width * (height / 2), width * 7 / 8 + width * (height / 2)};
        int background = 0, matches = 0;
        for (int candidate : edges) {
            int pixel = pixels[candidate], count = 0;
            if (Color.alpha(pixel) < 128) continue;
            for (int edge : edges) if (Color.alpha(pixels[edge]) >= 128
                    && colorDifference(pixel, pixels[edge]) < 60) count++;
            if (count > matches) { background = pixel; matches = count; }
        }
        boolean[] excluded = new boolean[pixels.length];
        if (matches >= 3) {
            int[] queue = new int[pixels.length];
            int head = 0, tail = 0;
            for (int seed : edges) if (!excluded[seed] && Color.alpha(pixels[seed]) >= 32
                    && colorDifference(background, pixels[seed]) < 60) {
                excluded[seed] = true; queue[tail++] = seed;
            }
            while (head < tail) {
                int point = queue[head++], x = point % width;
                int[] neighbors = {x > 0 ? point - 1 : point, x + 1 < width ? point + 1 : point,
                        point >= width ? point - width : point,
                        point < pixels.length - width ? point + width : point};
                for (int neighbor : neighbors) if (!excluded[neighbor]
                        && Color.alpha(pixels[neighbor]) >= 32
                        && colorDifference(background, pixels[neighbor]) < 60) {
                    excluded[neighbor] = true; queue[tail++] = neighbor;
                }
            }
        }
        Bitmap result = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        int visible = 0;
        for (int i = 0; i < pixels.length; i++) {
            int alpha = excluded[i] ? 0 : Color.alpha(pixels[i]);
            if (alpha >= 32) visible++;
            pixels[i] = Color.argb(alpha, 255, 255, 255);
        }
        if (visible < pixels.length / 100 || visible > pixels.length * 9 / 10) return null;
        result.setPixels(pixels, 0, width, 0, 0, width, height);
        return result;
    }

    private static int colorDifference(int a, int b) {
        return Math.abs(Color.red(a) - Color.red(b)) + Math.abs(Color.green(a) - Color.green(b))
                + Math.abs(Color.blue(a) - Color.blue(b));
    }

    // Cross-package icon names cannot be known as compile-time R references.
    @android.annotation.SuppressLint({"DiscouragedApi", "UseCompatLoadingForDrawables"})
    static android.graphics.drawable.Icon application(Context context, String app) {
        try {
            var target = context.getPackageManager().getApplicationInfo(app, PackageManager.GET_META_DATA);
            var resources = context.getPackageManager().getResourcesForApplication(target);
            var candidates = new java.util.LinkedHashSet<Integer>();
            if (target.metaData != null) {
                var keys = new java.util.ArrayList<>(target.metaData.keySet());
                java.util.Collections.sort(keys);
                for (String key : keys) {
                    String name = key.toLowerCase(java.util.Locale.ROOT);
                    if (name.contains("notification") && name.contains("icon") && !name.contains("color")
                            && target.metaData.get(key) instanceof Integer id) candidates.add(id);
                }
            }
            for (String name : NAMES) for (String type : new String[]{"drawable", "mipmap"}) {
                int id = resources.getIdentifier(name, type, app);
                if (id != 0) candidates.add(id);
            }
            for (int id : candidates) {
                if (id == 0 || id == target.icon) continue;
                try {
                    String type = resources.getResourceTypeName(id);
                    if (!type.equals("drawable") && !type.equals("mipmap")) continue;
                    Drawable drawable = resources.getDrawable(id, null);
                    if (drawable instanceof AdaptiveIconDrawable) continue;
                    Bitmap bitmap = draw(drawable);
                    if (mask(bitmap)) return android.graphics.drawable.Icon.createWithBitmap(bitmap);
                } catch (RuntimeException unavailable) { /* Try the next declared notification resource. */ }
            }
        } catch (PackageManager.NameNotFoundException | RuntimeException unavailable) { }
        return null;
    }

    static Bitmap draw(Drawable drawable) {
        Bitmap bitmap = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888);
        int width = Math.max(1, drawable.getIntrinsicWidth()), height = Math.max(1, drawable.getIntrinsicHeight());
        float scale = Math.min(96f / width, 96f / height);
        int w = Math.max(1, Math.round(width * scale)), h = Math.max(1, Math.round(height * scale));
        drawable.setBounds((96 - w) / 2, (96 - h) / 2, (96 + w) / 2, (96 + h) / 2);
        drawable.draw(new Canvas(bitmap)); return bitmap;
    }

    static boolean mask(Bitmap bitmap) {
        int visible = 0, reference = 0;
        for (int y = 0; y < bitmap.getHeight(); y++) for (int x = 0; x < bitmap.getWidth(); x++) {
            int pixel = bitmap.getPixel(x, y);
            if (Color.alpha(pixel) < 32) continue;
            if (visible++ == 0) reference = pixel;
            if (Math.abs(Color.red(pixel) - Color.red(reference)) > 20
                    || Math.abs(Color.green(pixel) - Color.green(reference)) > 20
                    || Math.abs(Color.blue(pixel) - Color.blue(reference)) > 20) return false;
        }
        return visible > 0 && visible < bitmap.getWidth() * bitmap.getHeight() * 0.95;
    }

    static Bitmap tint(Bitmap source, int color) {
        Bitmap bitmap = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        paint.setColorFilter(new PorterDuffColorFilter(color | 0xff000000, PorterDuff.Mode.SRC_IN));
        new Canvas(bitmap).drawBitmap(source, null, new android.graphics.Rect(0, 0, 96, 96), paint);
        return bitmap;
    }
}
