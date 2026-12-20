package com.coloros.mcs;

import android.content.Context;
import java.io.File;
import java.nio.file.Files;

final class PushMigration {
    static final String STATE = "dex_free_migration";
    static synchronized void prepare(Context context) throws Exception {
        var state = context.getSharedPreferences(STATE, 0);
        var enrollment = context.getSharedPreferences("enrollment_state", 0);
        if (enrollment.getBoolean("device_enrollment_accepted", false) && PushInputs.deviceId(context).isEmpty())
            throw new IllegalStateException("MIGRATION_DEVICE_STATE");
        if (!PushInputs.deviceId(context).isEmpty() && !DeviceEnrollment.accepted(context))
            throw new IllegalStateException("MIGRATION_ENROLLMENT_UNVERIFIED");
        if (context.getSharedPreferences(CnNotificationReceipt.STATE, 0).getInt("cursor", -1) < -1)
            throw new IllegalStateException("MIGRATION_CURSOR");
        if (state.getInt("version", 0) == 1) return;
        if (!state.edit().putInt("version", 1).commit()) throw new IllegalStateException("MIGRATION_COMMIT");
    }
    // Sync persistence is intentional: state must survive a process exit before proceeding.
    @android.annotation.SuppressLint("ApplySharedPref")
    static synchronized void connected(Context context) {
        if (!"release".equals(BuildConfig.BUILD_TYPE)) return;
        var state = context.getSharedPreferences(STATE, 0);
        if (state.getInt("version", 0) != 1) return;
        try {
            for (String name : new String[]{"classes.dex", "classes2.dex", "classes3.dex", "classes4.dex"})
                Files.deleteIfExists(new File(context.getFilesDir(), "mcs-crypto-research/" + name).toPath());
            state.edit().putBoolean("old_dex_removed", true).commit();
        } catch (java.io.IOException ignored) { /* Retry after a later verified heartbeat. */ }
    }
}
