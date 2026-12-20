package com.coloros.mcs;

import org.json.JSONException;
import org.json.JSONObject;

/** An app RegistrationID must come from an explicit successful app response, never a deviceId. */
final class AppRegistrationResponse {
    final int code;
    final boolean accepted;
    final String registrationId;
    final String errorHints;

    private AppRegistrationResponse(int status, int code, String id, String hints) {
        this.code = code;
        registrationId = id;
        errorHints = hints;
        accepted = status >= 200 && status < 300 && code == 0 && validId(id);
    }

    static boolean validId(String id) {
        return id != null && !id.isEmpty() && !"null".equals(id) && id.equals(id.trim())
                && id.length() <= 8192 && id.chars().noneMatch(Character::isISOControl);
    }

    static AppRegistrationResponse parse(int status, String response) throws JSONException {
        if (response.length() > 1024 * 1024) throw new IllegalArgumentException();
        DeviceEnrollmentResponse diagnostics = DeviceEnrollmentResponse.parse(status, response);
        JSONObject data = new JSONObject(response).optJSONObject("data");
        String id = data != null && data.opt("registrationId") instanceof String
                ? data.getString("registrationId") : "";
        return new AppRegistrationResponse(status, diagnostics.code, id, diagnostics.errorHints);
    }
}
