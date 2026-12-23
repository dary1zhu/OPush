package com.coloros.mcs;

import android.content.Context;
import java.util.Locale;
import java.util.Set;

/** Region routing recovered from the pinned MCS 5.36.4 distribution. */
final class ServiceRegion {
    enum Family { CN, OVERSEAS, EUROPE }

    enum Selection {
        AUTOMATIC("自动", ""), CHINA("中国大陆", "CN"),
        OVERSEAS("海外", "OTHER"), EUROPE("欧洲", "EUEX");

        final String label;
        final String code;

        Selection(String label, String code) {
            this.label = label;
            this.code = code;
        }
    }

    private static final String REGION_STATE = "enrollment_state";
    private static final String REGION_KEY = "service_region";
    private static final String SELECTION_KEY = "region_selection";
    static final String RESET_QUEUE_ON_ENROLLMENT = "reset_queue_on_enrollment";
    private static final Set<String> EUROPE_CODES = Set.of(
            "FR", "DE", "IT", "ES", "NL", "PL", "BE", "TR", "GB", "EUEX");

    final String code;
    final String flag;
    final String label;
    final Family family;
    final String httpDnsHost;
    final String shortHost;
    final String longHost;

    private ServiceRegion(String code, String flag, String label, Family family,
            String httpDnsHost, String shortHost, String longHost) {
        this.code = code;
        this.flag = flag;
        this.label = label;
        this.family = family;
        this.httpDnsHost = httpDnsHost;
        this.shortHost = shortHost;
        this.longHost = longHost;
    }

    static ServiceRegion resolve(String raw) {
        String code = normalize(raw);
        return switch (code) {
            case "CN" -> new ServiceRegion("CN", "🇨🇳", "中国大陆", Family.CN,
                    "httpdns-push-cn.heytapmobi.com",
                    "short.push.heytapmobi.com", "long.push.heytapmobi.com");
            case "US" -> overseas("US", "🇺🇸", "美国");
            case "IN" -> overseas("IN", "🇮🇳", "印度");
            case "FR" -> europe("FR", "🇫🇷", "法国");
            case "DE" -> europe("DE", "🇩🇪", "德国");
            case "IT" -> europe("IT", "🇮🇹", "意大利");
            case "ES" -> europe("ES", "🇪🇸", "西班牙");
            case "NL" -> europe("NL", "🇳🇱", "荷兰");
            case "PL" -> europe("PL", "🇵🇱", "波兰");
            case "BE" -> europe("BE", "🇧🇪", "比利时");
            case "TR" -> europe("TR", "🇹🇷", "土耳其");
            case "GB" -> europe("GB", "🇬🇧", "英国");
            case "EUEX" -> europe("EUEX", "🇪🇺", "欧洲");
            default -> {
                if (code.matches("[A-Z]{2}")) {
                    String flag = new String(Character.toChars(0x1F1E6 + code.charAt(0) - 'A'))
                            + new String(Character.toChars(0x1F1E6 + code.charAt(1) - 'A'));
                    yield overseas(code, flag, "海外");
                }
                yield new ServiceRegion("OTHER", "🌐", "其他地区", Family.OVERSEAS,
                        "httpdns-push.heytapmobile.com",
                        "short-push.heytapmobile.com", "long-push.heytapmobile.com");
            }
        };
    }

    static ServiceRegion runtime() {
        return resolve(PushInputs.region());
    }

    static ServiceRegion current(Context context) {
        Selection selected = selection(context);
        if (selected != Selection.AUTOMATIC) return resolve(selected.code);
        var state = context.getSharedPreferences(REGION_STATE, Context.MODE_PRIVATE);
        String stored = state.getString(REGION_KEY, "");
        return stored.isEmpty() ? runtime() : resolve(stored);
    }

    static Selection selection(Context context) {
        var state = context.getSharedPreferences(REGION_STATE, Context.MODE_PRIVATE);
        String code = state.getString(SELECTION_KEY, "");
        for (Selection selected : Selection.values()) {
            if (selected.code.equals(code)) return selected;
        }
        return Selection.AUTOMATIC;
    }

    static boolean select(Context context, Selection selected) {
        if (selection(context) == selected) return false;
        var state = context.getSharedPreferences(REGION_STATE, Context.MODE_PRIVATE);
        ServiceRegion target = selected == Selection.AUTOMATIC ? runtime() : resolve(selected.code);
        boolean changed = !current(context).code.equals(target.code);
        var edit = state.edit().putString(SELECTION_KEY, selected.code);
        if (changed) {
            if (!state.getString("device_id", "").isEmpty()) {
                edit.putBoolean(RESET_QUEUE_ON_ENROLLMENT, true);
            }
            edit.remove(REGION_KEY).remove("device_id").remove("device_enrollment_accepted");
        }
        if (!edit.commit()) throw new IllegalStateException("ENROLLMENT_STATE");
        return changed;
    }

    static void remember(Context context, ServiceRegion region) {
        context.getSharedPreferences(REGION_STATE, Context.MODE_PRIVATE).edit()
                .putString(REGION_KEY, region.code).commit();
    }

    static void backfill(Context context) {
        var state = context.getSharedPreferences(REGION_STATE, Context.MODE_PRIVATE);
        if (state.getString(REGION_KEY, "").isEmpty()) remember(context, current(context));
    }

    String displayName() {
        return flag + " " + code + " · " + label;
    }

    String endpointDescription() {
        return family == Family.CN ? "中国大陆官方入口 · CN 路径已验证"
                : family == Family.EUROPE ? "欧洲官方入口 · 待本区联调"
                : "海外官方入口 · 待本区联调";
    }

    String routeLabel() {
        return family == Family.CN ? "CN" : family == Family.EUROPE ? "EUEX" : "OVERSEAS";
    }

    private static ServiceRegion overseas(String code, String flag, String label) {
        return new ServiceRegion(code, flag, label, Family.OVERSEAS,
                "httpdns-push.heytapmobile.com",
                "short-push.heytapmobile.com", "long-push.heytapmobile.com");
    }

    private static ServiceRegion europe(String code, String flag, String label) {
        return new ServiceRegion(code, flag, label, Family.EUROPE,
                "httpdns-euex-push.heytapmobile.com",
                "short-push.heytapmobile.com", "long-push.heytapmobile.com");
    }

    private static String normalize(String raw) {
        if (raw == null) return "";
        return raw.trim().toUpperCase(Locale.ROOT);
    }

    static boolean isEuropeCode(String code) {
        return EUROPE_CODES.contains(normalize(code));
    }
}
