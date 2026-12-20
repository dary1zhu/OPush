package com.coloros.mcs;

import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;

/** UI-side client controls use the same partitions and cancellation rules as SDK commands. */
final class ReleaseClientControls {
    private ReleaseClientControls() {}

    static void setPaused(Context context, ReleaseDashboardState.Client client, boolean paused) throws Exception {
        requireAccepted(client);
        var state = ClientRegistrationStore.state(context, client.app(), client.mini());
        if (!state.edit().putBoolean("paused", paused).commit())
            throw new IllegalStateException("CLIENT_STATE_COMMIT");
        ServiceEventLog.record(context, paused ? "UI_CLIENT_PAUSED" : "UI_CLIENT_RESUMED");
    }

    static void setNotifications(Context context, ReleaseDashboardState.Client client, boolean enabled)
            throws Exception {
        requireAccepted(client);
        var state = ClientRegistrationStore.state(context, client.app(), client.mini());
        if (!state.edit().putInt("notification_switch", enabled ? 1 : 2).commit())
            throw new IllegalStateException("CLIENT_STATE_COMMIT");
        ServiceEventLog.record(context, enabled ? "UI_NOTIFICATIONS_ON" : "UI_NOTIFICATIONS_OFF");
    }

    static void openSettings(Context context, ReleaseDashboardState.Client client) throws Exception {
        requireAccepted(client);
        NotificationSettings.open(context, client.app(), client.mini());
        ServiceEventLog.record(context, "UI_NOTIFICATION_SETTINGS");
    }

    static void clearNotifications(Context context, ReleaseDashboardState.Client client) throws Exception {
        requireAccepted(client);
        NotificationLedger.cancel(context, client.app(), client.mini(), null);
        ServiceEventLog.record(context, "UI_NOTIFICATIONS_CLEARED");
    }

    static void requestReregistration(Context context, ReleaseDashboardState.Client client) throws Exception {
        if (client == null || !client.supported()) throw new IllegalArgumentException("CLIENT_UNSUPPORTED");
        boolean accepted = client.accepted();
        Intent launch = context.getPackageManager().getLaunchIntentForPackage(client.app());
        if (launch == null) throw new IllegalStateException("CLIENT_LAUNCHER");
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        var state = ClientRegistrationStore.state(context, client.app(), client.mini());
        if (accepted) {
            if (!state.edit().putBoolean("reregister_requested", true).commit())
                throw new IllegalStateException("CLIENT_STATE_COMMIT");
        } else {
            NotificationLedger.cancel(context, client.app(), client.mini(), null);
            ClientRegistrationStore.remove(context, client.app(), client.mini());
        }
        ServiceEventLog.recordDiagnostic(context, "UI_CLIENT_REREGISTRATION_REQUESTED",
                client.app(), "REQUEST", accepted ? "ACCEPTED" : "UNREGISTERED", "none");
        var manager = context.getSystemService(ActivityManager.class);
        if (manager != null) {
            try {
                manager.killBackgroundProcesses(client.app());
            } catch (RuntimeException ignored) {
                // The launcher can still start a fresh registration attempt.
            }
        }
        context.startActivity(launch);
    }

    private static void requireAccepted(ReleaseDashboardState.Client client) {
        if (client == null || !client.accepted()) throw new IllegalArgumentException("CLIENT_NOT_ACCEPTED");
    }
}
