package com.coloros.mcs;

import android.content.Context;
import android.os.Build;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

/** Captures the app's own uncaught exception without messages, arguments or user content. */
final class DiagnosticCrashHandler implements Thread.UncaughtExceptionHandler {
    private static volatile boolean installed;
    private final Context context;
    private final Thread.UncaughtExceptionHandler previous;

    private DiagnosticCrashHandler(Context context, Thread.UncaughtExceptionHandler previous) {
        this.context = context;
        this.previous = previous;
    }

    static void install(Context context) {
        if (installed) return;
        synchronized (DiagnosticCrashHandler.class) {
            if (installed) return;
            Thread.setDefaultUncaughtExceptionHandler(new DiagnosticCrashHandler(
                    context.getApplicationContext(), Thread.getDefaultUncaughtExceptionHandler()));
            installed = true;
        }
    }

    @Override public void uncaughtException(Thread thread, Throwable failure) {
        try {
            write(thread, failure);
            DiagnosticLog.append(context, "ERROR", "PROCESS_CRASH",
                    "未捕获异常 class=" + ServiceEventLog.exceptionType(failure));
        } catch (Throwable ignored) {
            // Never replace the original crash with a diagnostics failure.
        }
        var target = previous;
        if (target != null) target.uncaughtException(thread, failure);
    }

    private void write(Thread thread, Throwable failure) throws Exception {
        File directory = new File(context.getFilesDir(), DiagnosticLog.DIRECTORY);
        if (!directory.isDirectory() && !directory.mkdirs()) return;
        var text = new StringBuilder(4096)
                .append("time=").append(DiagnosticLog.now()).append('\n')
                .append("package=").append(context.getPackageName()).append('\n')
                .append("version=").append(BuildConfig.VERSION_NAME)
                .append('/').append(BuildConfig.VERSION_CODE).append('\n')
                .append("device=").append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
                .append(" sdk=").append(Build.VERSION.SDK_INT).append('\n')
                .append("process=").append(android.os.Process.myPid()).append('\n')
                .append("thread=").append(thread == null ? "unknown" : thread.getName()).append('\n');
        Throwable current = failure;
        for (int depth = 0; current != null && depth < 8; depth++) {
            text.append(depth == 0 ? "exception=" : "causedBy=")
                    .append(current.getClass().getName()).append('\n');
            StackTraceElement[] frames = current.getStackTrace();
            for (int i = 0; i < frames.length && i < 120; i++) {
                StackTraceElement frame = frames[i];
                text.append("  at ").append(frame.getClassName()).append('.')
                        .append(frame.getMethodName()).append('(')
                        .append(frame.getFileName() == null ? "unknown" : frame.getFileName())
                        .append(':').append(frame.getLineNumber()).append(")\n");
            }
            current = current.getCause();
        }
        String name = "crash-" + new java.text.SimpleDateFormat(
                "yyyyMMdd-HHmmss", java.util.Locale.ROOT).format(new java.util.Date()) + ".txt";
        byte[] bytes = text.toString().getBytes(StandardCharsets.UTF_8);
        try (var out = new FileOutputStream(new File(directory, name))) {
            out.write(bytes, 0, Math.min(bytes.length, 128 * 1024));
        }
        List<File> crashes = DiagnosticLog.crashes(context);
        for (int i = 3; i < crashes.size(); i++) crashes.get(i).delete();
    }
}
