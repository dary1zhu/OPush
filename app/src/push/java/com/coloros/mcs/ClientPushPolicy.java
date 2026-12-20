package com.coloros.mcs;

import android.content.Context;
import org.json.JSONObject;
import java.util.Calendar;

final class ClientPushPolicy {
    static void validateTime(String input) throws Exception {
        JSONObject j = new JSONObject(input);
        String[] days = j.getString("weekDays").split("&");
        if (days.length == 0 || days.length > 7) throw new IllegalArgumentException("DAYS");
        for (String day : days) if (Integer.parseInt(day) < 1 || Integer.parseInt(day) > 7) throw new IllegalArgumentException("DAYS");
        int start = minutes(j, "start"), end = minutes(j, "end");
        if (end < start) throw new IllegalArgumentException("TIME");
    }
    private static int minutes(JSONObject j, String prefix) throws Exception {
        int h = j.getInt(prefix + "Hour"), m = j.getInt(prefix + "Min");
        if (h < 0 || h > 23 || m < 0 || m > 59) throw new IllegalArgumentException("TIME");
        return h * 60 + m;
    }
    static boolean allows(Context c, String app, String mini, Calendar now) throws Exception {
        var s = ClientRegistrationStore.state(c, app, mini);
        if (s.getBoolean("paused", false) || s.getBoolean("cloud_unregistration_confirmed", false)
                || s.getInt("notification_switch", 0) == 2) return false;
        String time = s.getString("push_time", "");
        if (time.isEmpty()) return true;
        JSONObject j = new JSONObject(time);
        int weekday = (now.get(Calendar.DAY_OF_WEEK) + 5) % 7 + 1;
        boolean selected = java.util.Arrays.asList(j.getString("weekDays").split("&")).contains(Integer.toString(weekday));
        int minute = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);
        return selected && minute >= minutes(j, "start") && minute <= minutes(j, "end");
    }
}
