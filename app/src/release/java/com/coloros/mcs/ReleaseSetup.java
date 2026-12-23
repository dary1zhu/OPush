package com.coloros.mcs;

import android.content.Context;
import android.content.Intent;
import java.util.concurrent.atomic.AtomicBoolean;

/** UI-initiated setup; an explicit click may enroll this UID once, never another installation. */
final class ReleaseSetup {
    static final String STATE = "release_setup";
    private static final AtomicBoolean running = new AtomicBoolean();
    private interface Operation { void run(Context context) throws Exception; }

    static void selectRegion(Context context, ServiceRegion.Selection selection) {
        if (!running.compareAndSet(false, true)) throw new IllegalStateException("SETUP_RUNNING");
        try {
            if (!ServiceRegion.select(context, selection)) return;
            context.stopService(new Intent(context, CnSessionService.class));
            status(context, "SETUP_REQUIRED");
        } finally {
            running.set(false);
        }
    }

    // Sync persistence is intentional: state must survive a process exit before proceeding.
    @android.annotation.SuppressLint("ApplySharedPref")
    static void configure(Context context) {
        context.getSharedPreferences(ReleaseServiceController.STATE, 0).edit().putBoolean("enabled", true).commit();
        run(context, "VALIDATING", app -> {
            ReleaseRuntime.prepare(app);
            status(app, "CHECKING_PROTOCOL");
            ProtocolSelfCheck.verify();
            app.getSharedPreferences("owned_protocol_preflight", 0).edit()
                    .putInt("version", ProtocolSelfCheck.VERSION).putString("result", "OWNED_PROTOCOL_READY").commit();
            NativeCipher.load(app);
            if (!DeviceEnrollment.accepted(app)) {
                status(app, "ENROLLING_CN");
                var state = app.getSharedPreferences(STATE, Context.MODE_PRIVATE);
                int previous = state.getInt("enrollment_attempt", 0);
                if (previous < 0 || previous == Integer.MAX_VALUE) throw new IllegalStateException("ATTEMPT_COUNTER");
                int sequence = previous + 1;
                String report = "release_enrollment_attempt_" + sequence;
                var attempt = app.getSharedPreferences(report, 0);
                if (attempt.contains("result") || !state.edit()
                        .putInt("enrollment_attempt", sequence).putString("enrollment_report", report).commit())
                    throw new IllegalStateException("ATTEMPT_GUARD");
                String result = DeviceEnrollment.enroll(app, report);
                if (!"DEVICE_ENROLLMENT_ACCEPTED".equals(result)) {
                    recordEnrollmentFailure(app, attempt);
                    return;
                }
            }
            if (!CnSessionService.ready(app)) throw new IllegalStateException("SESSION_CONFIGURATION");
            status(app, "SETUP_COMPLETE");
            ReleaseServiceController.start(app);
        });
    }

    // Sync persistence is intentional: state must survive a process exit before proceeding.
    @android.annotation.SuppressLint("ApplySharedPref")
    private static void run(Context context, String stage, Operation operation) {
        if (!running.compareAndSet(false, true)) return;
        Context app = context.getApplicationContext();
        status(app, stage);
        try {
            if (CnSessionService.ready(app) && ReleaseServiceController.hasRuntime(app))
                ReleaseServiceController.start(app);
            else app.startForegroundService(new Intent(app, CompatibilityService.class));
        } catch (RuntimeException failure) {
            recordFailure(app, "OPEN_APP_REQUIRED", SetupFailure.fromException("START_SERVICE", failure));
            running.set(false); return;
        }
        new Thread(() -> {
            try { operation.run(app); }
            catch (Exception | LinkageError failure) {
                String failedStage = app.getSharedPreferences(STATE, 0).getString("status", "");
                recordFailure(app, "SETUP_FAILED", SetupFailure.fromException(failedStage, failure));
            } finally { running.set(false); }
        }, "release-setup").start();
    }

    static void recordEnrollmentFailure(Context context, android.content.SharedPreferences attempt) {
        recordFailure(context, "SETUP_FAILED", new SetupFailure(attempt.getString("stage", "ENROLLING_CN"),
                attempt.getString("failure_class", ""), attempt.getString("failure_reason", ""),
                attempt.getInt("http_status", 0), attempt.getInt("server_code", Integer.MIN_VALUE)));
    }

    @android.annotation.SuppressLint("ApplySharedPref")
    static void recordFailure(Context context, String status, SetupFailure failure) {
        context.getSharedPreferences(STATE, 0).edit().putString("status", status)
                .putString("failure_stage", failure.stage()).putString("failure_class", failure.type())
                .putString("failure_reason", failure.reason()).putInt("failure_http", failure.httpStatus())
                .putInt("failure_server_code", failure.serverCode()).commit();
        ServiceEventLog.recordDiagnostic(context, "SETUP_" + status, "", failure.stage(),
                failure.reason().isEmpty() ? status : failure.reason(),
                failure.type().isEmpty() ? "none" : failure.type());
    }

    // Sync persistence is intentional: state must survive a process exit before proceeding.
    @android.annotation.SuppressLint("ApplySharedPref")
    private static void status(Context context, String value) {
        ServiceEventLog.record(context, "SETUP_" + value);
        var edit = context.getSharedPreferences(STATE, Context.MODE_PRIVATE).edit().putString("status", value);
        if ("VALIDATING".equals(value) || "SETUP_COMPLETE".equals(value))
            edit.remove("failure_stage").remove("failure_class").remove("failure_reason")
                    .remove("failure_http").remove("failure_server_code");
        edit.commit();
    }
}
