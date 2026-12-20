package com.coloros.mcs;

import android.content.Context;
import android.graphics.Bitmap;
import com.highcapable.anip.sdk.Anip;
import com.highcapable.anip.sdk.config.AnipConfig;
import com.highcapable.anip.sdk.config.RemoteSource;
import java.io.File;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;
import kotlin.ResultKt;
import kotlin.coroutines.Continuation;
import kotlin.coroutines.CoroutineContext;
import kotlin.coroutines.intrinsics.IntrinsicsKt;
import kotlinx.coroutines.Job;
import kotlinx.coroutines.JobKt;

/** Official ANIP SDK. Global bundle refresh never runs on the message/ACK thread. */
final class NotificationIconCatalog {
    static final String STATE = "notification_icon_catalog";
    static final String SETTINGS = "notification_icon_settings";
    static final String CUSTOM_ICONS = "custom_icons";
    enum Mode {
        ORIGINAL("原始图标"), APPLICATION("应用通知图标"), ANIP("ANIP 适配图标");
        final String label;
        Mode(String label) { this.label = label; }
    }
    static final String COLORIZE = "colorize";
    static final String PROXY = "anip_proxy";

    static String proxy(Context context) {
        return context.getSharedPreferences(SETTINGS, 0).getString(PROXY, "");
    }

    static String normalizeProxy(String value) {
        String text = value.trim();
        if (text.isEmpty()) return "";
        if (!text.contains("://")) text = "https://" + text;
        java.net.URI url;
        try { url = java.net.URI.create(text); }
        catch (IllegalArgumentException invalid) { throw new IllegalArgumentException("请输入有效的 HTTPS 代理地址"); }
        if (!"https".equalsIgnoreCase(url.getScheme()) || url.getHost() == null
                || url.getRawUserInfo() != null || url.getRawQuery() != null || url.getRawFragment() != null
                || url.getPort() > 65535)
            throw new IllegalArgumentException("请输入 HTTPS 代理地址，不含账号、查询参数或片段");
        return url.toASCIIString().replaceAll("/+$", "");
    }

    static synchronized boolean setProxy(Context context, String value) {
        String normalized = normalizeProxy(value);
        if (current == null) current = new NotificationIconCatalog(context);
        synchronized (current) {
            if (current.updating.get()) return false;
            if (normalized.equals(proxy(context))) return true;
            context.getSharedPreferences(SETTINGS, 0).edit().putString(PROXY, normalized).apply();
            // A different route can be retried immediately without losing cache or success history.
            context.getSharedPreferences(STATE, 0).edit().remove("last_attempt").apply();
            current.lastCheck = 0;
            return true;
        }
    }

    static RemoteSource remoteSource(String proxy) {
        return RemoteSource.GitHub(RemoteSource.GITHUB_OFFICIAL_REPO_SLUG,
                proxy.isEmpty() ? null : (url, tag, asset) -> proxy + "/" + url);
    }
    private static final long AUTO_INTERVAL = 15 * 60_000L;
    private static final long MANUAL_INTERVAL = 15_000L;
    private static volatile NotificationIconCatalog current;
    private final Context context;
    private final AtomicBoolean updating = new AtomicBoolean();
    private volatile Anip sdk;
    private volatile long lastCheck;
    record Icon(Bitmap bitmap, Integer color) {}

    private NotificationIconCatalog(Context context) { this.context = context.getApplicationContext(); }

    static Mode mode(Context context) {
        var state = context.getSharedPreferences(SETTINGS, Context.MODE_PRIVATE);
        try { return Mode.valueOf(state.getString("mode", "")); }
        catch (IllegalArgumentException invalid) {
            return state.getBoolean(CUSTOM_ICONS, false) ? Mode.ANIP : Mode.ORIGINAL;
        }
    }

    static boolean colorizeEnabled(Context context) {
        return context.getSharedPreferences(SETTINGS, Context.MODE_PRIVATE)
                .getBoolean(COLORIZE, false);
    }

    static void setMode(Context context, Mode mode) {
        context.getSharedPreferences(SETTINGS, Context.MODE_PRIVATE).edit()
                .putString("mode", java.util.Objects.requireNonNull(mode).name()).apply();
    }

    static void setColorizeEnabled(Context context, boolean enabled) {
        context.getSharedPreferences(SETTINGS, Context.MODE_PRIVATE).edit()
                .putBoolean(COLORIZE, enabled).apply();
    }

    static synchronized void start(Context context) {
        if (current == null) current = new NotificationIconCatalog(context);
        current.refresh(false);
    }

    static synchronized boolean forceRefresh(Context context) {
        if (current == null) current = new NotificationIconCatalog(context);
        return current.refresh(true);
    }

    static String status(Context context) {
        String stored = context.getSharedPreferences(STATE, 0).getString("status", "idle");
        NotificationIconCatalog catalog = current;
        if ("updating".equals(stored) && (catalog == null || !catalog.updating.get()))
            return "interrupted";
        return stored;
    }

    private synchronized boolean refresh(boolean manual) {
        var state = context.getSharedPreferences(STATE, 0);
        long now = android.os.SystemClock.elapsedRealtime();
        long time = System.currentTimeMillis();
        if (updating.get()) return false;
        RemoteSource source = remoteSource(proxy(context));
        boolean fetchDue = (manual || time - state.getLong("last_success", 0) >= 24 * 60 * 60_000L)
                && time - state.getLong("last_attempt", 0) >= (manual ? MANUAL_INTERVAL : AUTO_INTERVAL);
        // A new process must load its disk cache even while network checks are throttled.
        if (manual ? !fetchDue : sdk != null && (!fetchDue || now - lastCheck < AUTO_INTERVAL))
            return false;
        updating.set(true);
        lastCheck = now;
        if (fetchDue) state.edit().putLong("last_attempt", time)
                .putString("status", "updating").putString("detail", "").apply();
        Thread worker = new Thread(() -> {
            String stage = "reload";
            try {
                Anip library = sdk;
                if (library == null) {
                    library = new Anip(context, new AnipConfig(null, new File(context.getFilesDir(), "anip-icons"), source));
                    sdk = library;
                    Anip reload = library;
                    boolean cached = NotificationIconCatalog.<Boolean>await(reload::reload, 10000);
                    if (!fetchDue) state.edit().putString("status", cached ? "cached" : "empty").apply();
                }
                if (!fetchDue) return;
                stage = "fetch";
                library.getConfig().setSource(source);
                Anip fetch = library;
                Anip.FetchResult result = NotificationIconCatalog.<Anip.FetchResult>await(fetch::fetch, 60000);
                String detail = diagnostic(result.getStatus().name() + ": " + result.getMessage());
                var edit = state.edit().putString("status", result.isOk() ? "ready" : "update_failed")
                        .putString("detail", detail);
                if (result.isOk()) edit.putLong("last_success", System.currentTimeMillis());
                edit.apply();
                ServiceEventLog.recordIconRefresh(context, detail);
            } catch (Exception | LinkageError failure) {
                failed(stage, failure);
            } finally { updating.set(false); }
        }, "anip-resource-update");
        try {
            worker.setDaemon(true);
            worker.start();
            return true;
        } catch (RuntimeException | LinkageError failure) {
            failed("start", failure);
            updating.set(false);
            return false;
        }
    }

    private void failed(String stage, Throwable failure) {
        if (failure instanceof java.util.concurrent.ExecutionException && failure.getCause() != null)
            failure = failure.getCause();
        String detail = stage + ": " + failure.getClass().getSimpleName();
        context.getSharedPreferences(STATE, 0).edit()
                .putString("status", "update_failed").putString("detail", detail).apply();
        ServiceEventLog.recordIconRefresh(context, detail);
    }

    private static String diagnostic(String message) {
        String safe = message.replaceAll("https?://\\S+", "[URL]").replaceAll("\\p{Cntrl}", " ");
        return safe.substring(0, Math.min(safe.length(), 240));
    }

    static Icon find(String app) {
        NotificationIconCatalog catalog = current;
        if (catalog == null || catalog.sdk == null) return null;
        catalog.refresh(false);
        try {
            var icon = catalog.sdk.getIcon(app);
            if (icon == null) return null;
            Bitmap bitmap = NotificationIconCatalog.<Bitmap>await(icon::loadBitmap, 1000);
            return bitmap == null ? null : new Icon(bitmap, icon.getColor());
        } catch (Exception | LinkageError unavailable) { return null; }
    }

    private static <T> T await(Function<Continuation<T>, Object> call, long timeout) throws Exception {
        var result = new CompletableFuture<T>();
        Job job = JobKt.Job((Job) null);
        Continuation<T> continuation = new Continuation<>() {
            @Override public CoroutineContext getContext() { return job; }
            @Override public void resumeWith(Object value) {
                try {
                    ResultKt.throwOnFailure(value);
                    @SuppressWarnings("unchecked") T typed = (T) value;
                    result.complete(typed);
                } catch (Throwable failure) { result.completeExceptionally(failure); }
            }
        };
        try {
            Object value = call.apply(continuation);
            if (value != IntrinsicsKt.getCOROUTINE_SUSPENDED()) continuation.resumeWith(value);
            return result.get(timeout, TimeUnit.MILLISECONDS);
        }
        catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); throw interrupted; }
        finally { job.cancel((java.util.concurrent.CancellationException) null); }
    }
}
