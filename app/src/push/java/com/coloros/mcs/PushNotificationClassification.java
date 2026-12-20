package com.coloros.mcs;

/** Public OPPO API category codes; display labels do not come from message text. */
public enum PushNotificationClassification {
    NORMAL("普通通知"), IM("即时聊天及音视频通话"), ACCOUNT("账号与资产通知"),
    DEVICE_REMINDER("设备提醒"), ORDER("订单与物流通知"), TODO("日程与待办通知"),
    SUBSCRIPTION("订阅通知"), NEWS("新闻资讯"), CONTENT("内容推荐"), MARKETING("营销通知"), SOCIAL("社交动态");

    public final String channelName;
    PushNotificationClassification(String label) { channelName = label; }

    private static PushNotificationClassification known(String code) {
        if (code == null || code.isEmpty()) return null;
        try { return valueOf(code); } catch (IllegalArgumentException unknown) { return null; }
    }

    static PushNotificationClassification from(McsNotificationMessage m) {
        for (String code : new String[]{m.secondClassify, m.firstClassify, m.classifyChannelId}) {
            var found = known(code);
            if (found != null) return found;
        }
        return m.isCommercial ? MARKETING : NORMAL;
    }

    public String channelId(String app) { return scope(NotificationPublisher.defaultPushChannel(app)); }
    String scope(String base) { return this == NORMAL ? base : base + "_class_" + name(); }

    static String requestedChannel(McsNotificationMessage m) {
        String requested = m.classifyChannelId.isEmpty() ? m.channelId : m.classifyChannelId;
        if (requested.isEmpty() || requested.equals("Heytap PUSH") || requested.equals("OPPO PUSH") || requested.equals("OPPO Push"))
            return from(m).channelId(m.targetPackage());
        return requested;
    }

    public static String managedName(String id) {
        if (!id.equals(NotificationPublisher.PUSH_CHANNEL_PREFIX) && !id.startsWith(NotificationPublisher.PUSH_CHANNEL_PREFIX + "_")) return null;
        for (var kind : values()) if (kind != NORMAL && id.endsWith("_class_" + kind.name())) return kind.channelName;
        return NORMAL.channelName;
    }
}
