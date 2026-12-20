package com.coloros.mcs;

import android.content.Context;
import android.os.Process;
import android.util.Log;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import org.json.JSONObject;

/**
 * Append-only JSON-lines history behind the bounded UI event list.
 * Files stay inside the app sandbox; nothing here is exported until the user picks a destination.
 */
final class DiagnosticLog {
    static final String DIRECTORY = "diagnostic-log";
    private static final long MAX_FILE_BYTES = 1L << 20;
    private static final long MAX_AGE_MS = 7L * 24 * 60 * 60 * 1000;
    private static final int MAX_FILES = 8;
    private static final int PRUNE_EVERY = 16;
    private static final String TAG = "OPlusPush";
    private static final Object LOCK = new Object();
    private static long sequence;
    private static int writes;

    private DiagnosticLog() {}

    static void append(Context context, String level, String event, String message) {
        if (context == null || event == null || event.isEmpty()) return;
        synchronized (LOCK) {
            try {
                File directory = directory(context);
                if (!directory.isDirectory() && !directory.mkdirs()) return;
                var item = new JSONObject();
                item.put("ts", now());
                item.put("seq", ++sequence);
                item.put("pid", Process.myPid());
                item.put("tid", Process.myTid());
                item.put("level", level == null ? "INFO" : level);
                item.put("event", event);
                item.put("msg", message == null ? "" : message);
                byte[] line = (item + "\n").getBytes(StandardCharsets.UTF_8);
                File file = new File(directory, "events-" + Process.myPid() + ".jsonl");
                if (file.length() > 0 && file.length() + line.length > MAX_FILE_BYTES) rotate(file);
                try (var out = new FileOutputStream(file, true)) {
                    out.write(line);
                }
                if (++writes % PRUNE_EVERY == 0) prune(directory);
            } catch (Exception failure) {
                Log.w(TAG, "诊断日志写入失败 error=" + ServiceEventLog.exceptionType(failure));
            }
        }
    }

    static String now() {
        var format = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSXXX", Locale.ROOT);
        format.setTimeZone(TimeZone.getDefault());
        return format.format(new Date());
    }

    /** Oldest first, so callers can concatenate the files in order. */
    static List<File> history(Context context) {
        File[] files = list(context);
        if (files == null) return List.of();
        Arrays.sort(files, Comparator.comparingLong(File::lastModified)
                .thenComparing(File::getName));
        return List.copyOf(Arrays.asList(files));
    }

    static List<File> crashes(Context context) {
        File directory = directory(context);
        File[] files = directory.listFiles((dir, name) -> name.startsWith("crash-") && name.endsWith(".txt"));
        if (files == null) return List.of();
        Arrays.sort(files, Comparator.comparingLong(File::lastModified).reversed());
        return List.copyOf(Arrays.asList(files));
    }

    static void clear(Context context) {
        synchronized (LOCK) {
            File[] files = directory(context).listFiles((dir, name) ->
                    name.startsWith("events-") || name.startsWith("crash-"));
            if (files == null) return;
            for (File file : files) file.delete();
        }
    }

    private static File[] list(Context context) {
        return directory(context).listFiles((dir, name) ->
                name.startsWith("events-") && name.contains(".jsonl"));
    }

    private static File directory(Context context) {
        return new File(context.getFilesDir(), DIRECTORY);
    }

    private static void rotate(File file) {
        File previous = new File(file.getParentFile(), file.getName() + ".1");
        if (previous.exists() && !previous.delete()) return;
        if (!file.renameTo(previous)) file.delete();
    }

    private static void prune(File directory) {
        File[] files = list(directory);
        if (files == null) return;
        long cutoff = System.currentTimeMillis() - MAX_AGE_MS;
        for (File file : files) if (file.lastModified() < cutoff) file.delete();
        files = list(directory);
        if (files == null || files.length <= MAX_FILES) return;
        Arrays.sort(files, Comparator.comparingLong(File::lastModified));
        for (int i = 0; i < files.length - MAX_FILES; i++) files[i].delete();
    }

    private static File[] list(File directory) {
        return directory.listFiles((dir, name) ->
                name.startsWith("events-") && name.contains(".jsonl"));
    }
}
