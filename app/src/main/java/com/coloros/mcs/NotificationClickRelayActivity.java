package com.coloros.mcs;

import android.app.Activity;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;

/**
 * Transparent click relay used only to test the OEM-style service/relay launch path.
 *
 * <p>The notification framework owns the relay, so the target receives a launch from the
 * provider app rather than from SystemUI. The target and its extras remain unchanged.</p>
 */
public final class NotificationClickRelayActivity extends Activity {
    static final String EXTRA_TARGET = "com.coloros.mcs.extra.CLICK_TARGET";
    static final String EXTRA_TARGET_INTENT = "com.coloros.mcs.extra.CLICK_TARGET_INTENT";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        try {
            Intent target;
            if (Build.VERSION.SDK_INT >= 33) {
                target = getIntent().getParcelableExtra(EXTRA_TARGET_INTENT, Intent.class);
            } else {
                android.os.Parcelable value = getIntent().getParcelableExtra(EXTRA_TARGET_INTENT);
                target = value instanceof Intent ? (Intent) value : null;
            }
            if (target != null) startActivity(target);
        } finally {
            finish();
            overridePendingTransition(0, 0);
        }
    }
}
