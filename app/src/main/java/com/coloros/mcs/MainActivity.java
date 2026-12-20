package com.coloros.mcs;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.os.Bundle;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

public final class MainActivity extends Activity {
    private TextView details;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(28, 45, 28, 28);
        TextView intro = new TextView(this);
        intro.setText(R.string.poc_intro);
        root.addView(intro);
        Button start = new Button(this);
        start.setText(R.string.poc_start);
        start.setOnClickListener(v -> startForegroundService(new Intent(this, CompatibilityService.class)));
        root.addView(start);
        Button stop = new Button(this);
        stop.setText(R.string.poc_stop);
        stop.setOnClickListener(v -> stopService(new Intent(this, CompatibilityService.class)));
        root.addView(stop);
        details = new TextView(this);
        root.addView(details);
        Button refresh = new Button(this);
        refresh.setText(R.string.poc_refresh);
        refresh.setOnClickListener(v -> update());
        root.addView(refresh);
        Button clear = new Button(this);
        clear.setText(R.string.poc_clear);
        clear.setOnClickListener(v -> { ProbeState.clear(this); update(); });
        root.addView(clear);
        setContentView(root);
        update();
    }

    @Override
    protected void onResume() {
        super.onResume();
        update();
    }

    private void update() {
        ApplicationInfo info = getApplicationInfo();
        boolean system = (info.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
        details.setText(getString(R.string.poc_details, getPackageName(), system, ProbeState.summary(this)));
    }
}
