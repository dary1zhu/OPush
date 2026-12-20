package com.coloros.mcs;

import android.content.SharedPreferences;
import org.json.JSONArray;

/** Only server-requested content filtering; hashes share the receipt/cursor transaction. */
final class MessageContentDedup {
    private final JSONArray content, sameApp, messages, tasks;
    MessageContentDedup(SharedPreferences state) throws Exception {
        content = new JSONArray(state.getString("content_dedup_v1", "[]"));
        sameApp = new JSONArray(state.getString("same_app_content_dedup_v1", "[]"));
        messages = new JSONArray(state.getString("message_ids_v1", "[]"));
        tasks = new JSONArray(state.getString("task_ids_v1", "[]"));
    }
    static String key(String app, String mini, String text) throws Exception {
        return text.isEmpty() ? "" : SdkRequest.hash(app + "\u0000" + mini + "\u0000" + text);
    }
    boolean duplicate(String key, boolean distinct, boolean filter) {
        return !key.isEmpty() && (distinct && contains(content, key) || filter && contains(sameApp, key));
    }
    boolean identifiers(String app, String mini, McsPushEnvelope.Push push) throws Exception {
        String message = key(app, mini, push.messageId), task = key(app, mini, push.taskId);
        return !message.isEmpty() && contains(messages, message) || !task.isEmpty() && contains(tasks, task);
    }
    void rememberIdentifiers(String app, String mini, McsPushEnvelope.Push push, SharedPreferences.Editor edit) throws Exception {
        String message = key(app, mini, push.messageId), task = key(app, mini, push.taskId);
        if (!message.isEmpty()) add(messages, message, 51);
        if (!task.isEmpty()) add(tasks, task, 51);
        edit.putString("message_ids_v1", messages.toString()).putString("task_ids_v1", tasks.toString());
    }
    void remember(String key, boolean distinct, boolean filter, SharedPreferences.Editor edit) throws Exception {
        if (!key.isEmpty()) {
            if (distinct) add(content, key, 51);
            if (filter) add(sameApp, key, 101);
        }
        edit.putString("content_dedup_v1", content.toString()).putString("same_app_content_dedup_v1", sameApp.toString());
    }
    private static boolean contains(JSONArray values, String key) {
        for (int i = 0; i < values.length(); i++) if (key.equals(values.optString(i))) return true;
        return false;
    }
    private static void add(JSONArray values, String key, int max) {
        if (contains(values, key)) return;
        while (values.length() >= max) values.remove(0);
        values.put(key);
    }
}
