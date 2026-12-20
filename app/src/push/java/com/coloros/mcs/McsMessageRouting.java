package com.coloros.mcs;

import android.app.ActivityManager;
import android.content.Context;
import org.json.JSONObject;

/** OPPO Data/Notification/DataOrNotification selection, without guessing process liveness. */
final class McsMessageRouting {
    enum Foreground { TARGET, OTHER, UNKNOWN }

    static Foreground foreground(Context c, String app) {
        try {
            var processes = c.getSystemService(ActivityManager.class).getRunningAppProcesses();
            if (processes != null) for (var process : processes) {
                if (process.importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND)
                    return app.equals(process.processName) ? Foreground.TARGET : Foreground.OTHER;
            }
        } catch (SecurityException unavailable) { }
        return Foreground.UNKNOWN;
    }

    static boolean notification(Context c, McsDataMessage data, Foreground foreground) throws Exception {
        if (data.messageType != 1 && (data.messageType != 10 || foreground != Foreground.OTHER)) return false;
        if (data.notification == null) return false;
        if (data.notification.appNotificationVerify && ClientRegistrationStore.state(c, data.targetPackage(),
                data.miniPackage()).getInt("notification_switch", 0) == 0) return false;
        try {
            JSONObject condition = new JSONObject(data.notificationCondition);
            long appMin = minimum(condition.getJSONObject("app_version"), data.targetPackage());
            long mcsMin = minimum(condition.getJSONObject("mcs_version"), c.getPackageName());
            var pm = c.getPackageManager();
            return version(pm.getPackageInfo(data.targetPackage(), 0)) >= appMin
                    && BuildConfig.MCS_VERSION_CODE >= mcsMin;
        } catch (org.json.JSONException | android.content.pm.PackageManager.NameNotFoundException invalid) {
            return false; // Stock keeps the data path when conversion conditions cannot be proven.
        }
    }

    private static long version(android.content.pm.PackageInfo info) {
        return android.os.Build.VERSION.SDK_INT >= 28 ? info.getLongVersionCode() : info.versionCode;
    }

    private static long minimum(JSONObject versions, String app) throws org.json.JSONException {
        long value = new JSONObject(versions.getString(app)).getLong("app_version_code");
        if (value <= 0) throw new org.json.JSONException("VERSION");
        return value;
    }
}
