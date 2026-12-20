package com.coloros.mcs;

import android.content.Context;

final class ReleaseRuntime {
    static void prepare(Context context) throws Exception {
        VendorRuntime.prepare(context);
        PushMigration.prepare(context);
    }
}
