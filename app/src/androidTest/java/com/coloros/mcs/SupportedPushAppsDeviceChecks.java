package com.coloros.mcs;

import android.content.Context;
import android.os.Bundle;
import java.util.HashSet;

/** Read-only discovery check; no package list, tokens or message data leave the device. */
final class SupportedPushAppsDeviceChecks {
    static void run(android.app.Instrumentation test, Bundle out) throws Exception {
        Context context = test.getTargetContext();
        var before = SdkFeatureDeviceChecks.snapshot(context);
        var supported = SupportedPushApps.query(context);
        String testPackage = test.getContext().getPackageName();
        if (!supported.contains(testPackage)) throw new IllegalStateException("DISABLED_SDK_MISSING");
        var dashboard = ReleaseDashboardState.read(context);
        var represented = new HashSet<String>();
        int unregistered = 0;
        for (var client : dashboard.clients) {
            if (client.supported() != supported.contains(client.app()))
                throw new IllegalStateException("DISCOVERY_STATUS");
            represented.add(client.app());
            if (client.supported() && !client.accepted()) unregistered++;
        }
        if (!represented.containsAll(supported)) throw new IllegalStateException("DISCOVERY_MISSING");
        if (!before.toString().equals(SdkFeatureDeviceChecks.snapshot(context).toString()))
            throw new IllegalStateException("DISCOVERY_CHANGED_STATE");
        out.putInt("supported_packages", supported.size());
        out.putInt("client_partitions", dashboard.clients.size());
        out.putInt("unregistered_partitions", unregistered);
        out.putBoolean("all_supported_packages_visible", true);
        out.putBoolean("registration_and_receipt_unchanged", true);
        out.putBoolean("disabled_dual_action_test_app_discovered", true);
    }
}
