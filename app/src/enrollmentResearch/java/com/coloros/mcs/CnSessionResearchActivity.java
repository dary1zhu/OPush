package com.coloros.mcs;

import android.app.Activity;
import android.os.Bundle;
import android.os.SystemClock;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** One bounded CN session with spaced heartbeats and encrypted PUBLISH observation. */
public final class CnSessionResearchActivity extends Activity {
    static final String REPORT_NAME = "cn_session_research_v19";
    static final int REQUESTED_PORT = 8080;
    static final int PING_ROUNDS = 8;
    static final int PING_INTERVAL_MS = 30000;
    static final int MAX_PAYLOAD = 65536;
    private TextView status;
    private Button send;
    private SessionInputsResearchActivity.Prepared prepared;
    private long preparedAt;
    private boolean destroyed;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        status = new TextView(this);
        status.setText("Preparing own CN session offline. No network request yet.");
        layout.addView(status);
        send = new Button(this);
        send.setText("Execute CN session attempt 19 ONCE");
        send.setEnabled(false);
        send.setFilterTouchesWhenObscured(true);
        send.setOnClickListener(v -> dispatch());
        layout.addView(send);
        setContentView(layout);
        var report = getSharedPreferences(REPORT_NAME, MODE_PRIVATE);
        if (report.contains("result")) { status.setText(report.getString("result", "UNKNOWN")); return; }
        var contract = getSharedPreferences("connect_contract_preflight", MODE_PRIVATE);
        if (contract.getInt("downlink_codec_cases", 0) != 441
                || contract.getInt("push_envelope_cases", 0) != 45) {
            status.setText("Offline downlink contract comparison required. No network request.");
            return;
        }
        new Thread(() -> {
            var candidate = IndependentSessionResearch.prepare(this);
            runOnUiThread(() -> {
                if (destroyed) { candidate.close(); return; }
                prepared = candidate;
                preparedAt = SystemClock.elapsedRealtime();
                boolean ready = "SESSION_INPUTS_READY".equals(candidate.result) && candidate.frame != null;
                status.setText(ready ? "Offline preflight passed. Ready for one CN session attempt."
                        : candidate.result + ". No connection opened.");
                send.setEnabled(ready);
            });
        }, "cn-session-offline-prepare").start();
    }

    private void dispatch() {
        send.setEnabled(false);
        var report = getSharedPreferences(REPORT_NAME, MODE_PRIVATE);
        if (report.contains("result")) return;
        if (prepared == null || prepared.frame == null || SystemClock.elapsedRealtime() - preparedAt > 120000) {
            status.setText("Fresh offline preflight required. No request sent."); return;
        }
        if (!report.edit().putString("result", "RUNNING").commit()) {
            status.setText("Attempt guard unavailable. No request sent."); return;
        }
        var current = prepared;
        prepared = null;
        try {
            startForegroundService(new android.content.Intent(this, CompatibilityService.class));
        } catch (RuntimeException e) {
            current.close();
            report.edit().putString("result", "CN_SESSION_FAILED")
                    .putString("stage", "FOREGROUND_SERVICE_START")
                    .putBoolean("connect_write_started", false).commit();
            status.setText("Foreground session service unavailable. No network request.");
            return;
        }
        status.setText("One CN session attempt running. No automatic retries or message delivery.");
        new Thread(() -> connect(current), "cn-session-once").start();
    }

    private void connect(SessionInputsResearchActivity.Prepared current) {
        try {
            CnSessionConnection.run(getApplicationContext(), current, REPORT_NAME,
                    new CnSessionConnection.Control(), false);
        } finally {
            stopService(new android.content.Intent(this, CompatibilityService.class));
        }
        String summary = getSharedPreferences(REPORT_NAME, MODE_PRIVATE)
                .getString("result", "CN_SESSION_FAILED");
        runOnUiThread(() -> { if (!destroyed) status.setText(summary); });
    }

    @Override public void onDestroy() {
        destroyed = true;
        if (prepared != null) { prepared.close(); prepared = null; }
        super.onDestroy();
    }
}
