package com.coloros.mcs;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Explicit user controls only; Intents contain actions and no credentials or private identifiers. */
public final class CnServiceActivity extends Activity {
    private final Handler refresh = new Handler(Looper.getMainLooper());
    private TextView status;
    private final Runnable update = new Runnable() {
        @Override public void run() { showStatus(); refresh.postDelayed(this, 1000); }
    };

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        var layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        status = new TextView(this);
        layout.addView(status);
        var start = new Button(this);
        start.setText("Start CN background session");
        start.setFilterTouchesWhenObscured(true);
        start.setOnClickListener(v -> startForegroundService(new Intent(this, CnSessionService.class)
                .setAction(CnSessionService.START)));
        layout.addView(start);
        var stop = new Button(this);
        stop.setText("Stop CN background session");
        stop.setFilterTouchesWhenObscured(true);
        stop.setOnClickListener(v -> {
            stopService(new Intent(this, CompatibilityService.class));
            startService(new Intent(this, CnSessionService.class).setAction(CnSessionService.STOP));
        });
        layout.addView(stop);
        setContentView(layout);
    }

    private void showStatus() {
        var state = getSharedPreferences(CnSessionService.STATE, MODE_PRIVATE);
        String attempt = state.getString("attempt_report", "");
        var report = getSharedPreferences(attempt.isEmpty() ? "cn_service_no_attempt" : attempt, MODE_PRIVATE);
        status.setText("CN background session\n"
                + "Phase: " + state.getString("phase", "STOPPED")
                + "\nRun: " + state.getInt("run_sequence", 0)
                + "\nConnections: " + state.getInt("attempts", 0)
                + "\nCONNACK accepted: " + report.getBoolean("initial_connack_accepted", false)
                + "\nHeartbeat responses: " + report.getInt("ping_responses", 0)
                + "\nNotification handled: " + report.getBoolean("cursor_committed", false)
                + "\nACK written: " + report.getBoolean("publish_ack_written", false)
                + "\nUses the existing private OEM runtime and own enrollment."
                + "\nNo enrollment, SDK callback or test send is performed.");
    }

    @Override public void onResume() { super.onResume(); refresh.post(update); }
    @Override public void onPause() { refresh.removeCallbacks(update); super.onPause(); }
}
