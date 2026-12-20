package com.coloros.mcs;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.BitmapDrawable;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/** App-private snapshots of the icon a notification would use before mode replacement. */
final class NotificationIconPreview {
    static final String STATE = "notification_icon_preview";
    static final String DIR = "notification-icon-preview";
    private static final String ENTRIES = "entries";
    private static final int MAX_ENTRIES = 32;
    private static final int ICON_SIZE = 96;
    private static final int MAX_ENCODED_BYTES = 128 * 1024;
    private static final Object LOCK = new Object();
    private static final ExecutorService WRITER = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "notification-icon-preview");
        thread.setDaemon(true);
        return thread;
    });

    record Snapshot(Bitmap bitmap, long at, String source) {}

    private NotificationIconPreview() {}

    static void remember(Context context, String app, NotificationImage.Result original) {
        remember(context, app, original, System.currentTimeMillis());
    }

    static void remember(Context context, String app, NotificationImage.Result original, long at) {
        if (context == null || !validPackage(app) || at <= 0) return;
        Bitmap source = original == null ? null : original.bitmap();
        rememberBitmap(context, app, source, source == null ? "application" : "message", at);
    }

    static void rememberAsync(Context context, String app, NotificationImage.Result original) {
        if (context == null || !validPackage(app)) return;
        try {
            Context target = context.getApplicationContext();
            if (target == null) target = context;
            Bitmap source = original == null ? null : original.bitmap();
            Bitmap copy = source == null ? null : source.copy(Bitmap.Config.ARGB_8888, false);
            if (source != null && copy == null) return;
            String origin = copy == null ? "application" : "message";
            long at = System.currentTimeMillis();
            Context application = target;
            WRITER.execute(() -> {
                try {
                    rememberBitmap(application, app, copy, origin, at);
                } finally {
                    if (copy != null) copy.recycle();
                }
            });
        } catch (RuntimeException | LinkageError | OutOfMemoryError ignored) {
            // Delivery must not depend on a diagnostic preview snapshot.
        }
    }

    static boolean awaitIdle(long timeoutMs) {
        Future<?> barrier = WRITER.submit(() -> { });
        try {
            barrier.get(Math.max(1L, timeoutMs), TimeUnit.MILLISECONDS);
            return true;
        } catch (Exception failure) {
            barrier.cancel(true);
            return false;
        }
    }

    private static void rememberBitmap(Context context, String app, Bitmap source,
            String origin, long at) {
        Bitmap normalized = null;
        try {
            if (source == null) source = localOriginal(context, app);
            if (source == null) return;
            normalized = normalize(context, source);
            if (normalized == null) return;
            var encoded = new ByteArrayOutputStream();
            if (!normalized.compress(Bitmap.CompressFormat.PNG, 100, encoded)) return;
            byte[] png = encoded.toByteArray();
            if (png.length == 0 || png.length > MAX_ENCODED_BYTES) return;
            synchronized (LOCK) {
                File directory = new File(context.getFilesDir(), DIR);
                if (!directory.isDirectory() && !directory.mkdirs()) return;
                String key = key(app);
                File destination = new File(directory, key + ".png");
                File staging = File.createTempFile("icon-preview-", ".tmp", directory);
                try {
                    try (var output = new FileOutputStream(staging)) {
                        output.write(png);
                        output.getFD().sync();
                    }
                    Files.move(staging.toPath(), destination.toPath(),
                            StandardCopyOption.REPLACE_EXISTING);
                } finally {
                    if (staging.exists()) staging.delete();
                }
                JSONObject entries = entries(context);
                entries.put(key, new JSONObject().put("at", at).put("source", origin));
                prune(entries, directory);
                context.getSharedPreferences(STATE, Context.MODE_PRIVATE).edit()
                        .putString(ENTRIES, entries.toString()).commit();
            }
        } catch (Exception | LinkageError | OutOfMemoryError ignored) {
            // Icon previews are diagnostic UI only; delivery must never depend on them.
        } finally {
            if (normalized != null) normalized.recycle();
        }
    }

    static Snapshot read(Context context, String app) {
        if (context == null || !validPackage(app)) return null;
        synchronized (LOCK) {
            try {
                String key = key(app);
                JSONObject entry = entries(context).optJSONObject(key);
                if (entry == null) return null;
                File file = new File(new File(context.getFilesDir(), DIR), key + ".png");
                Bitmap bitmap = BitmapFactory.decodeFile(file.getAbsolutePath());
                if (bitmap == null) return null;
                return new Snapshot(bitmap, entry.optLong("at", 0),
                        entry.optString("source", "message"));
            } catch (Exception | LinkageError ignored) {
                return null;
            }
        }
    }

    static Bitmap localOriginal(Context context, String app) {
        try {
            var icon = NotificationGlyph.original(context, app);
            var drawable = icon == null ? null : icon.loadDrawable(context);
            return drawable == null ? null : NotificationGlyph.draw(drawable);
        } catch (Exception | LinkageError ignored) {
            return null;
        }
    }

    static int entryCount(Context context) {
        synchronized (LOCK) {
            return entries(context).length();
        }
    }

    private static JSONObject entries(Context context) {
        try {
            String raw = context.getSharedPreferences(STATE, Context.MODE_PRIVATE)
                    .getString(ENTRIES, "{}");
            return new JSONObject(raw);
        } catch (Exception invalid) {
            return new JSONObject();
        }
    }

    private static void prune(JSONObject entries, File directory) {
        while (entries.length() > MAX_ENTRIES) {
            String oldestKey = null;
            long oldest = Long.MAX_VALUE;
            var keys = entries.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                JSONObject entry = entries.optJSONObject(key);
                long at = entry == null ? Long.MIN_VALUE : entry.optLong("at", Long.MIN_VALUE);
                if (oldestKey == null || at < oldest) {
                    oldestKey = key;
                    oldest = at;
                }
            }
            if (oldestKey == null) return;
            entries.remove(oldestKey);
            new File(directory, oldestKey + ".png").delete();
        }
    }

    private static Bitmap normalize(Context context, Bitmap source) {
        if (source.getWidth() == ICON_SIZE && source.getHeight() == ICON_SIZE)
            return source.copy(Bitmap.Config.ARGB_8888, false);
        return NotificationGlyph.draw(new BitmapDrawable(context.getResources(), source));
    }

    private static String key(String app) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256")
                .digest(app.getBytes(StandardCharsets.UTF_8));
        return McsSessionMaterial.hex(digest, false);
    }

    private static boolean validPackage(String app) {
        return app != null && app.matches("[A-Za-z][A-Za-z0-9_]*(?:\\.[A-Za-z0-9_]+)+");
    }
}
