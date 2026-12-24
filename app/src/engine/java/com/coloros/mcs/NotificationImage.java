package com.coloros.mcs;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.Proxy;
import java.net.URL;
import java.util.Arrays;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** Optional, memory-only logo loading. Failure must never prevent text delivery. */
final class NotificationImage {
    static final int MAX_BYTES = 2 * 1024 * 1024, MAX_SIDE = 256, TIMEOUT_MS = 4000;
    private static final ThreadPoolExecutor WORKERS = new ThreadPoolExecutor(0, 2, 30,
            TimeUnit.SECONDS, new SynchronousQueue<>(), task -> {
                Thread thread = new Thread(task, "push-notification-image");
                thread.setDaemon(true); return thread;
            });
    record Result(Bitmap bitmap, String status) {}
    record Pair(Result large, Result small) {}
    private record Download(java.util.concurrent.Future<Result> future, Result immediate) {}
    interface ConnectionFactory { HttpURLConnection open(URL url) throws IOException; }

    static Result load(String value) { return load(value, NotificationImage::openInternet); }

    static Result small(String value) {
        return small(load(value));
    }

    static Result small(Result image) {
        if (image.bitmap() != null && (image.bitmap().getWidth() > 96 || image.bitmap().getHeight() > 96))
            return new Result(null, "too_large");
        return image;
    }

    static Result load(String value, ConnectionFactory connections) {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(TIMEOUT_MS);
        Download pending = begin(value, connections);
        try { return await(pending, deadline); }
        finally { cancel(pending); }
    }

    static Pair pair(String logo, String option) {
        return pair(logo, option, NotificationImage::openInternet);
    }

    static Pair pair(String logo, String option, ConnectionFactory connections) {
        // Both optional images share one total deadline. No second blocking budget or duplicate
        // download for identical URLs, and fast completed results remain usable on timeout.
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(TIMEOUT_MS);
        boolean same = java.util.Objects.equals(logo, option);
        Download large = begin(logo, connections);
        Download icon = same ? large : begin(option, connections);
        try {
            Result first = await(large, deadline);
            Result second = same ? first : await(icon, deadline);
            return new Pair(first, small(second));
        } finally {
            cancel(large);
            if (!same) cancel(icon);
        }
    }

    private static Download begin(String value, ConnectionFactory connections) {
        if (value == null || value.isEmpty()) return new Download(null, new Result(null, "absent"));
        URL url;
        try { url = imageUrl(value); }
        catch (IOException | RuntimeException invalid) { return new Download(null, new Result(null, "invalid_url")); }
        try { return new Download(WORKERS.submit(() -> fetch(url, connections)), null); }
        catch (java.util.concurrent.RejectedExecutionException busy) {
            return new Download(null, new Result(null, "unavailable"));
        }
    }

    private static Result await(Download pending, long deadline) {
        if (pending.future() == null) return pending.immediate();
        try {
            return pending.future().get(Math.max(0L, deadline - System.nanoTime()), TimeUnit.NANOSECONDS);
        } catch (java.util.concurrent.TimeoutException timeout) {
            return new Result(null, "timeout");
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt(); return new Result(null, "unavailable");
        } catch (java.util.concurrent.ExecutionException failure) {
            return new Result(null, "unavailable");
        }
    }

    private static void cancel(Download download) {
        if (download.future() != null) download.future().cancel(true);
    }

    static URL imageUrl(String value) throws IOException {
        if (value.length() > 8192 || value.chars().anyMatch(c -> c <= 32 || c == 127))
            throw new IOException("IMAGE_URL");
        URL url = new URL(value);
        if ((!"https".equals(url.getProtocol()) && !"http".equals(url.getProtocol()))
                || url.getHost().isEmpty() || url.getUserInfo() != null || url.getRef() != null
                || url.getPort() != -1 && url.getPort() != 443
                    && !("http".equals(url.getProtocol()) && url.getPort() == 80))
            throw new IOException("IMAGE_URL");
        // Legacy avatar URLs often use HTTP; try the same resource with TLS, never weaken app policy.
        return new URL("https", url.getHost(), -1, url.getFile());
    }

    private static HttpURLConnection openInternet(URL url) throws IOException {
        for (InetAddress address : InetAddress.getAllByName(url.getHost())) {
            if (address.isAnyLocalAddress() || address.isLoopbackAddress() || address.isLinkLocalAddress()
                    || address.isSiteLocalAddress() || address.isMulticastAddress()
                    || address.getAddress().length == 16 && (address.getAddress()[0] & 0xfe) == 0xfc)
                throw new IOException("IMAGE_ADDRESS");
        }
        return (HttpURLConnection) url.openConnection(Proxy.NO_PROXY);
    }

    private static Result fetch(URL initial, ConnectionFactory connections) {
        URL url = initial;
        for (int redirects = 0; redirects <= 3 && !Thread.currentThread().isInterrupted(); redirects++) {
            HttpURLConnection connection = null;
            try {
                connection = connections.open(url);
                connection.setInstanceFollowRedirects(false);
                connection.setConnectTimeout(1500); connection.setReadTimeout(1500);
                connection.setUseCaches(false);
                connection.setRequestProperty("Accept", "image/*");
                connection.setRequestProperty("Accept-Encoding", "identity");
                int code = connection.getResponseCode();
                if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                    String location = connection.getHeaderField("Location");
                    if (location == null) return new Result(null, "unavailable");
                    url = imageUrl(new URL(url, location).toExternalForm()); continue;
                }
                if (code != 200) return new Result(null, "unavailable");
                if (connection.getContentLengthLong() > MAX_BYTES) return new Result(null, "too_large");
                try (var input = connection.getInputStream(); var bytes = new ByteArrayOutputStream()) {
                    byte[] buffer = new byte[8192];
                    for (int n; (n = input.read(buffer)) != -1;) {
                        if (Thread.currentThread().isInterrupted()) return new Result(null, "timeout");
                        if (n > MAX_BYTES - bytes.size()) return new Result(null, "too_large");
                        bytes.write(buffer, 0, n);
                    }
                    byte[] encoded = bytes.toByteArray();
                    try { return decode(encoded); }
                    finally { Arrays.fill(encoded, (byte) 0); }
                }
            } catch (IOException | RuntimeException failure) {
                return new Result(null, "unavailable");
            } finally { if (connection != null) connection.disconnect(); }
        }
        return new Result(null, "unavailable");
    }

    static Result decode(byte[] encoded) {
        if (encoded.length > MAX_BYTES) return new Result(null, "too_large");
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(encoded, 0, encoded.length, options);
        if (options.outWidth <= 0 || options.outHeight <= 0) return new Result(null, "bad_image");
        if (options.outWidth > 8192 || options.outHeight > 8192
                || (long) options.outWidth * options.outHeight > 16 * 1024 * 1024)
            return new Result(null, "too_large");
        options.inJustDecodeBounds = false;
        options.inSampleSize = 1;
        while ((options.outWidth + options.inSampleSize - 1) / options.inSampleSize > MAX_SIDE
                || (options.outHeight + options.inSampleSize - 1) / options.inSampleSize > MAX_SIDE)
            options.inSampleSize *= 2;
        Bitmap bitmap = BitmapFactory.decodeByteArray(encoded, 0, encoded.length, options);
        return new Result(bitmap, bitmap == null ? "bad_image" : "loaded");
    }
}
