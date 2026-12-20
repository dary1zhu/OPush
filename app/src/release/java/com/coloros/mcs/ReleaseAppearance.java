package com.coloros.mcs;

import android.content.Context;
import android.content.res.Configuration;

/** Console-only appearance preference; it never changes push-service configuration. */
final class ReleaseAppearance {
    private static final String SETTINGS = "release_appearance";
    private static final String KEY_MODE = "mode";

    enum Mode {
        SYSTEM("跟随系统"), LIGHT("浅色"), DARK("深色");

        final String label;
        Mode(String label) { this.label = label; }
    }

    private ReleaseAppearance() {}

    static Mode get(Context context) {
        return Mode.valueOf(context.getSharedPreferences(SETTINGS, Context.MODE_PRIVATE)
                .getString(KEY_MODE, Mode.SYSTEM.name()));
    }

    static void set(Context context, Mode mode) {
        if (!context.getSharedPreferences(SETTINGS, Context.MODE_PRIVATE).edit()
                .putString(KEY_MODE, java.util.Objects.requireNonNull(mode).name()).commit())
            throw new IllegalStateException("Unable to persist appearance preference");
    }

    static Context apply(Context base) {
        Mode mode = get(base);
        if (mode == Mode.SYSTEM) return base;
        Configuration config = new Configuration(base.getResources().getConfiguration());
        config.uiMode = (config.uiMode & ~Configuration.UI_MODE_NIGHT_MASK)
                | (mode == Mode.DARK ? Configuration.UI_MODE_NIGHT_YES : Configuration.UI_MODE_NIGHT_NO);
        return base.createConfigurationContext(config);
    }
}
