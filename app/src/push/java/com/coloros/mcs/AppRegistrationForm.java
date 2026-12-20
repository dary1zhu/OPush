package com.coloros.mcs;

import java.util.HashMap;
import java.util.Map;

/** Refresh the signed timestamp after manual review, without signing the previous signature. */
final class AppRegistrationForm {
    static byte[] encodeForSend(Map<String, String> prepared, String secret, long now) throws Exception {
        if (now <= 0) throw new IllegalArgumentException();
        Map<String, String> fields = new HashMap<>(prepared);
        fields.remove("sign");
        fields.put("timestamp", Long.toString(now));
        fields.put("sign", EnrollmentSigner.sign(fields, secret));
        return DeviceEnrollmentForm.encode(fields);
    }
}
