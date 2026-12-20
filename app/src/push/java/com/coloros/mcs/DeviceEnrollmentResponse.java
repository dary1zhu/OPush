package com.coloros.mcs;

import org.json.JSONException;
import org.json.JSONObject;

/** A device ID from a valid cloud response, never an application RegistrationID. */
final class DeviceEnrollmentResponse {
    final int code;
    final String deviceId;
    final boolean accepted;
    final String errorHints;

    private DeviceEnrollmentResponse(int status, int code, String deviceId, String message) {
        this.code = code;
        this.deviceId = deviceId;
        accepted = status >= 200 && status < 300 && code == 0
                && !deviceId.isEmpty() && !"null".equals(deviceId);
        // Diagnostic word matches only; never a trusted explanation or authorization signal.
        String text = message.toLowerCase(java.util.Locale.ROOT);
        String[][] terms = {{"SIGNATURE", "sign", "签名"}, {"PARAMETERS", "param", "参数"},
                {"VERSION", "version", "版本"}, {"DEVICE", "device", "设备"},
                {"TIME", "timestamp", "expired", "过期", "时间"},
                {"AUTH", "auth", "appkey", "app_key", "鉴权", "授权"},
                {"ROUTE", "route", "region", "not found", "dns", "路由", "地区"}};
        java.util.List<String> hints = new java.util.ArrayList<>();
        for (String[] group : terms) {
            for (int i = 1; i < group.length; i++) {
                if (text.contains(group[i])) { hints.add(group[0]); break; }
            }
        }
        errorHints = hints.isEmpty() ? "UNCLASSIFIED" : String.join(",", hints);
    }

    static DeviceEnrollmentResponse parse(int status, String response) throws JSONException {
        JSONObject object = new JSONObject(response);
        int code = object.opt("code") instanceof Integer ? object.getInt("code") : Integer.MIN_VALUE;
        JSONObject data = object.optJSONObject("data");
        String id = data != null && data.opt("deviceId") instanceof String ? data.getString("deviceId") : "";
        Object message = object.opt("msg");
        if (!(message instanceof String)) message = object.opt("message");
        return new DeviceEnrollmentResponse(status, code, id, message instanceof String ? (String) message : "");
    }
}
