package com.coloros.mcs;

import android.content.ComponentName;
import android.content.Intent;
import android.os.Bundle;

import java.util.LinkedHashMap;
import java.util.Map;

/** Fixed recipient and explicit successful cloud result; encryption is not sender authentication. */
final class RegistrationCallbackFrame {
    @FunctionalInterface interface Encryptor { String encrypt(String value, boolean aes) throws Exception; }
    static final String PERMISSION = "com.coloros.mcs.permission.SEND_MCS_MESSAGE";
    static final String SERVICE = "com.wzn556.notifyme.service.OPushCompMsgSvc";
    static final String ACTION = "com.coloros.mcs.action.RECEIVE_MCS_MESSAGE";
    static final String HEYTAP_ACTION = "com.heytap.mcs.action.RECEIVE_MCS_MESSAGE";

    static Intent encode(Bundle request, String registrationId, Encryptor encrypt, boolean aes) throws Exception {
        return encode(null, request, registrationId, encrypt, aes);
    }

    static Intent encode(android.content.Context context, Bundle request, String registrationId,
            Encryptor encrypt, boolean aes) throws Exception {
        if (!AppRegistrationResponse.validId(registrationId)) throw new IllegalArgumentException();
        return encodeCommand(context, request, 12289, 0, registrationId, encrypt, aes);
    }

    static Intent encodeCommand(android.content.Context context, Bundle request, int command, int code,
            String content, Encryptor encrypt, boolean aes) throws Exception {
        Bundle checked = new SdkRequest(request).fields;
        String appPackage = checked.getString("appPackage");
        Intent intent = context == null
                ? new Intent(ACTION).setComponent(new ComponentName(appPackage, SERVICE))
                : resolveTarget(context, appPackage);
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("type", "4105"); fields.put("command", Integer.toString(command)); fields.put("code", Integer.toString(code));
        fields.put("appPackage", appPackage); fields.put("content", content == null ? "" : content);
        fields.put("appKey", checked.getString("appKey")); fields.put("appSecret", checked.getString("appSecret"));
        try {
            for (Map.Entry<String, String> field : fields.entrySet()) {
                String value = encrypt.encrypt(field.getValue(), aes);
                if (value == null || (!field.getValue().isEmpty() && value.isEmpty()) || value.length() > 65536) throw new IllegalStateException();
                intent.putExtra(field.getKey(), value);
            }
            String mini = new org.json.JSONObject(checked.getString("extra")).optString("miniProgramPkg", "");
            if (!mini.isEmpty()) intent.putExtra("miniProgramPkg", mini);
            return intent;
        } finally { fields.clear(); checked.clear(); }
    }

    static Intent resolveTarget(android.content.Context context, String appPackage) {
        Intent color = new Intent(ACTION).setPackage(appPackage);
        if (context.getPackageManager().queryIntentServices(color, 0).size() > 0) return color;
        return new Intent(HEYTAP_ACTION).setPackage(appPackage);
    }
}
