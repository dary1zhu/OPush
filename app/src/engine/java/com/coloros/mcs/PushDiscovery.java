package com.coloros.mcs;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

final class PushDiscovery {
    private static final long MAX_AGE_MS = 30 * 60_000L;
    private static final long FRESH_MS = 60_000L;
    private final Context context;
    private final ServiceRegion region;
    private final SharedPreferences cache;
    private final GenericAppRegistration.ConnectionFactory connections;
    private final String longKey;
    private final String shortKey;
    private JSONObject pending;
    int status;

    PushDiscovery(Context context, ServiceRegion region) {
        this(context, region, url -> (HttpURLConnection) url.openConnection(Proxy.NO_PROXY));
    }

    PushDiscovery(Context context, ServiceRegion region, GenericAppRegistration.ConnectionFactory connections) {
        this.context = context;
        this.region = region;
        this.connections = connections;
        cache = context.getSharedPreferences("push_routes", Context.MODE_PRIVATE);
        longKey = region.code + ".long";
        shortKey = region.code + ".short";
    }

    private String fetch(CnSessionConnection.Control control) throws Exception {
        status = 0;
        var connection = connections.open(PushInputs.discovery(context, region));
        try {
            PushHttp.configure(connection);
            if (control != null) {
                control.attach(connection);
                connection.setConnectTimeout(10000);
                connection.setReadTimeout(10000);
            }
            status = connection.getResponseCode();
            if (status != 200) throw new IOException("HTTPDNS_STATUS");
            return PushHttp.read(connection.getInputStream());
        } finally {
            connection.disconnect();
            if (control != null) control.clearDiscovery();
        }
    }

    private boolean transientFailure(IOException error) {
        if (Thread.currentThread().isInterrupted()) return false;
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof javax.net.ssl.SSLException || cause instanceof java.net.ProtocolException
                    || cause instanceof java.security.cert.CertificateException) return false;
        }
        return status == 429 || status >= 500 || (status == 0 || status == 200)
                && (error instanceof java.net.UnknownHostException || error instanceof java.net.SocketException
                || error instanceof java.net.SocketTimeoutException || error instanceof java.io.EOFException);
    }

    HttpDnsRoutes.RouteTarget shortTarget() throws Exception {
        String response;
        try {
            response = fetch(null);
        } catch (IOException error) {
            if (!transientFailure(error)) throw error;
            if (region.family == ServiceRegion.Family.CN) return HttpDnsRoutes.cnTarget();
            var saved = read(shortKey, MAX_AGE_MS);
            if (saved == null) throw error;
            return HttpDnsRoutes.deviceTarget(region, saved.toString());
        }
        var target = HttpDnsRoutes.deviceTarget(region, response);
        if (region.family != ServiceRegion.Family.CN) {
            var root = new JSONObject(response);
            var route = new JSONObject().put("ip", target.endpoint().getHost()).put("port", 80);
            var saved = metadata(root).put(region.shortHost, new JSONArray().put(route));
            cache.edit().putString(shortKey, saved.toString()).apply();
        }
        return target;
    }

    List<InetSocketAddress> longTargets(CnSessionConnection.Control control) throws Exception {
        control.check();
        pending = null;
        var fresh = read(longKey, FRESH_MS);
        if (fresh != null) return List.of(cachedAddress(fresh));
        String response;
        try {
            response = fetch(control);
        } catch (IOException error) {
            control.check();
            if (!transientFailure(error)) throw error;
            var saved = read(longKey, MAX_AGE_MS);
            if (saved == null) throw error;
            return List.of(cachedAddress(saved));
        }
        var root = new JSONObject(response);
        var routes = root.getJSONArray(region.longHost);
        if (routes.length() == 0 || routes.length() > 64)
            throw new IllegalArgumentException("LONG_ROUTE_COUNT");
        var targets = new ArrayList<InetSocketAddress>();
        for (int index = 0; index < routes.length() && targets.size() < 3; index++) {
            var route = routes.optJSONObject(index);
            if (route == null || !(route.opt("port") instanceof Integer)
                    || route.getInt("port") != CnSessionConfig.REQUESTED_PORT) continue;
            try {
                var address = HttpDnsRoutes.longEndpoint(route);
                if (!targets.contains(address)) targets.add(address);
            } catch (IllegalArgumentException invalid) {
                if (targets.isEmpty()) throw invalid;
            }
        }
        if (targets.isEmpty()) throw new IllegalArgumentException("LONG_ROUTE_PORT");
        pending = metadata(root);
        return targets;
    }

    private InetSocketAddress cachedAddress(JSONObject saved) throws JSONException {
        var address = HttpDnsRoutes.longEndpoint(saved);
        if (address.getPort() != CnSessionConfig.REQUESTED_PORT)
            throw new IllegalArgumentException("LONG_ROUTE_PORT");
        return address;
    }

    void accepted(InetSocketAddress address) throws JSONException {
        if (pending == null) return;
        pending.put("ip", address.getAddress().getHostAddress()).put("port", address.getPort());
        cache.edit().putString(longKey, pending.toString()).apply();
    }

    void discardLong() {
        cache.edit().remove(longKey).apply();
    }

    private JSONObject metadata(JSONObject root) throws JSONException {
        long seconds = Math.max(0L, Math.min(MAX_AGE_MS / 1000, root.optLong("ttl", MAX_AGE_MS / 1000)));
        return new JSONObject().put("saved", System.currentTimeMillis()).put("valid", seconds * 1000);
    }

    private JSONObject read(String key, long limit) {
        try {
            String value = cache.getString(key, null);
            if (value == null) return null;
            var saved = new JSONObject(value);
            long age = System.currentTimeMillis() - saved.getLong("saved");
            if (age >= 0 && age < Math.min(limit, saved.getLong("valid"))) {
                if (key.equals(longKey)) cachedAddress(saved);
                else HttpDnsRoutes.deviceTarget(region, value);
                return saved;
            }
        } catch (JSONException | IOException | IllegalArgumentException | ClassCastException invalid) {
            cache.edit().remove(key).apply();
        }
        return null;
    }
}
