package com.coloros.mcs;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import java.util.Set;
import java.util.TreeSet;

/** Manifest-level OPPO/Heytap SDK discovery, independent of registration state. */
final class SupportedPushApps {
    private SupportedPushApps() {}

    enum Provider {
        TPNS("TPNS", "com.tencent.android.tpush."),
        JPUSH("极光", "cn.jpush.android."),
        GETUI("个推", "com.igexin."),
        UNKNOWN("未识别", "");

        final String label;
        final String componentPrefix;
        Provider(String label, String componentPrefix) {
            this.label = label;
            this.componentPrefix = componentPrefix;
        }
    }

    /** Component evidence identifies bundled SDKs, not which route delivered a message. */
    static Set<Provider> providers(Context context, String app) {
        Set<Provider> result = java.util.EnumSet.noneOf(Provider.class);
        try {
            var info = context.getPackageManager().getPackageInfo(app,
                    PackageManager.GET_SERVICES | PackageManager.GET_RECEIVERS
                            | PackageManager.GET_PROVIDERS | PackageManager.MATCH_DISABLED_COMPONENTS
                            | PackageManager.MATCH_DISABLED_UNTIL_USED_COMPONENTS);
            addProviders(result, info.services);
            addProviders(result, info.receivers);
            addProviders(result, info.providers);
        } catch (PackageManager.NameNotFoundException | RuntimeException ignored) {
            // Removed or hidden packages stay unclassified; do not guess from the app name.
        }
        if (result.isEmpty()) result.add(Provider.UNKNOWN);
        return result;
    }

    private static void addProviders(Set<Provider> result, android.content.pm.ComponentInfo[] components) {
        if (components == null) return;
        for (var component : components) {
            if (component == null || component.name == null) continue;
            for (var provider : Provider.values()) {
                if (provider != Provider.UNKNOWN && component.name.startsWith(provider.componentPrefix))
                    result.add(provider);
            }
        }
    }

    static Set<String> query(Context context) {
        Set<String> packages = new TreeSet<>();
        int flags = PackageManager.MATCH_DISABLED_COMPONENTS
                | PackageManager.MATCH_DISABLED_UNTIL_USED_COMPONENTS;
        for (String action : new String[]{RegistrationCallbackFrame.ACTION,
                RegistrationCallbackFrame.HEYTAP_ACTION}) {
            for (var match : context.getPackageManager().queryIntentServices(new Intent(action), flags)) {
                if (match.serviceInfo != null && match.serviceInfo.packageName != null
                        && !match.serviceInfo.packageName.isEmpty()
                        && !context.getPackageName().equals(match.serviceInfo.packageName))
                    packages.add(match.serviceInfo.packageName);
            }
        }
        return packages;
    }

    static boolean installed(Context context, String app) {
        try {
            context.getPackageManager().getApplicationInfo(app, 0);
            return true;
        } catch (PackageManager.NameNotFoundException | RuntimeException ignored) {
            return false;
        }
    }
}
