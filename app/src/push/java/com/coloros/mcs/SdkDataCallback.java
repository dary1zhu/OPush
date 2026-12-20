package com.coloros.mcs;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import java.net.ProtocolException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;

/** 4103 is only used for real DataMessage payloads, never ordinary notification pushes. */
final class SdkDataCallback {
    static Intent target(Context c, String app) throws ProtocolException {
        for (String action : new String[]{RegistrationCallbackFrame.ACTION, RegistrationCallbackFrame.HEYTAP_ACTION}) {
            var matches = c.getPackageManager().queryIntentServices(new Intent(action).setPackage(app), 0);
            for (var match : matches) {
                var service = match.serviceInfo;
                if (service == null || !app.equals(service.packageName) || !service.exported || !service.enabled
                        || service.applicationInfo == null || !service.applicationInfo.enabled) continue;
                if (service.permission != null && !service.permission.isEmpty()
                        && c.checkSelfPermission(service.permission) != android.content.pm.PackageManager.PERMISSION_GRANTED) continue;
                return new Intent(action).setPackage(app).setComponent(new ComponentName(app, service.name));
            }
        }
        throw new ProtocolException("DATA_CALLBACK_SERVICE_UNAVAILABLE");
    }

    static Intent encode(Intent target, McsPushEnvelope.Push push, McsDataMessage data,
            RegistrationCallbackFrame.Encryptor encrypt, boolean aes) throws Exception {
        var values = new LinkedHashMap<String, String>();
        values.put("type", "4103"); values.put("message", "4103");
        values.put("messageID", Integer.toString(push.sequence)); values.put("taskID", push.taskId);
        values.put("appPackage", data.targetPackage()); values.put("notifyID", Integer.toString(data.notifyId));
        values.put("miniProgramPkg", data.miniPackage()); values.put("appID", data.appId);
        values.put("content", new String(data.content, StandardCharsets.UTF_8));
        values.put("globalID", push.messageId); values.put("description", data.description);
        Intent encoded = new Intent(target);
        try {
            for (var field : values.entrySet()) {
                String value = encrypt.encrypt(field.getValue(), aes);
                if (value == null || (!field.getValue().isEmpty() && value.isEmpty())) throw new IllegalStateException("DATA_CALLBACK_CRYPTO");
                encoded.putExtra(field.getKey(), value);
            }
            return encoded;
        } finally { values.clear(); }
    }

    static void deliver(Context c, McsPushEnvelope.Push push, McsDataMessage data) throws Exception {
        Intent encoded = encode(target(c, data.targetPackage()), push, data,
                SdkCallbackCrypto::encrypt, SdkCallbackCrypto.usesAes(c, data.targetPackage()));
        try {
            var component = RegistrationCallbackDelivery.start(c, encoded);
            if (component == null || !data.targetPackage().equals(component.getPackageName()))
                throw new ProtocolException("DATA_CALLBACK_START_REJECTED");
        } finally { encoded.replaceExtras((Bundle) null); }
    }
}
