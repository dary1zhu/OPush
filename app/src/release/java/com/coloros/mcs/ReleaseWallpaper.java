package com.coloros.mcs;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.ImageDecoder;
import android.net.Uri;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.StandardCopyOption;

final class ReleaseWallpaper {
    private static final int MAX_EDGE = 2048;

    private ReleaseWallpaper() {}

    static Bitmap decode(Context context, Uri photo) throws IOException {
        return ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.getContentResolver(), photo),
                (decoder, info, source) -> {
                    decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                    var size = info.getSize();
                    int longest = Math.max(size.getWidth(), size.getHeight());
                    if (longest > MAX_EDGE) {
                        double scale = (double) MAX_EDGE / longest;
                        decoder.setTargetSize(Math.max(1, (int) (size.getWidth() * scale)),
                                Math.max(1, (int) (size.getHeight() * scale)));
                    }
                });
    }

    static Bitmap load(Context context) throws IOException {
        try (var input = Files.newInputStream(file(context).toPath())) {
            var bitmap = BitmapFactory.decodeStream(input);
            if (bitmap == null) throw new IOException("WALLPAPER_DECODE");
            return bitmap;
        } catch (NoSuchFileException missing) {
            return null;
        }
    }

    static void save(Context context, Bitmap bitmap) throws IOException {
        File temporary = File.createTempFile("wallpaper-", ".webp", context.getNoBackupFilesDir());
        try {
            try (var output = new FileOutputStream(temporary)) {
                if (!bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSY, 92, output))
                    throw new IOException("WALLPAPER_ENCODE");
                output.getFD().sync();
            }
            Files.move(temporary.toPath(), file(context).toPath(),
                    StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporary.toPath());
        }
    }

    static void clear(Context context) throws IOException {
        Files.deleteIfExists(file(context).toPath());
    }

    private static File file(Context context) {
        return new File(context.getNoBackupFilesDir(), "console-wallpaper.webp");
    }
}
