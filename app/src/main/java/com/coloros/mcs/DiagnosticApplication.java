package com.coloros.mcs;

import android.app.Application;

public final class DiagnosticApplication extends Application {
    @Override public void onCreate() {
        super.onCreate();
        if (getPackageName().equals(Application.getProcessName())) {
            ServiceEventLog.clearOnUpgrade(this);
        }
        DiagnosticCrashHandler.install(this);
    }
}
