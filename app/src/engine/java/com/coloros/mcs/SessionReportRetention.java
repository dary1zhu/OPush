package com.coloros.mcs;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.File;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/** Bounded history of finished service diagnostics. Never selects cursor, enrollment or client state. */
final class SessionReportRetention {
    static final int RUN_LIMIT = 16, ATTEMPT_LIMIT = 64;
    static final long GRACE_MS = 5 * 60_000L;
    private static final Pattern REPORT = Pattern.compile("cn_service_run_([1-9][0-9]*)(?:_attempt_([1-9][0-9]*))?");
    private static final Set<String> RUN_TERMINALS = Set.of("STOPPED", "SERVICE_DESTROYED",
            "PROCESS_INTERRUPTED", "INTERRUPTED", "LOCAL_FAILURE", "INPUTS_FAILED",
            "ATTEMPT_GUARD_FAILED", "CONNECTION_FAILED", "MESSAGE_BLOCKED", "NETWORK_CALLBACK_FAILED");
    private record Report(File file, String name, int run, int attempt) {}

    static void prune(Context context, String activeRun) {
        prune(context, activeRun, System.currentTimeMillis());
    }

    static void prune(Context context, String activeRun, long now) {
        // Best-effort housekeeping on the session worker, never part of the connection/receipt guard.
        try {
            if (!"release".equals(BuildConfig.BUILD_TYPE)) return;
            SharedPreferences state = context.getSharedPreferences(CnSessionService.STATE, Context.MODE_PRIVATE);
            if (!activeRun.equals(state.getString("run_report", ""))) return;
            int sequence = state.getInt("run_sequence", 0);
            if (sequence <= 0 || !activeRun.equals("cn_service_run_" + sequence)) return;
            File dir = new File(context.getApplicationInfo().dataDir, "shared_prefs");
            File[] files = dir.listFiles((parent, name) -> name.startsWith("cn_service_run_") && name.endsWith(".xml"));
            if (files == null || files.length <= RUN_LIMIT + ATTEMPT_LIMIT) {
                // Many attempts can accumulate within one run, so still count each class separately.
                if (files == null || files.length <= RUN_LIMIT) return;
            }
            List<Report> runs = new ArrayList<>(), attempts = new ArrayList<>();
            for (File file : files) {
                if (!file.isFile()) continue;
                String name = file.getName().substring(0, file.getName().length() - 4);
                var match = REPORT.matcher(name);
                if (!match.matches()) continue;
                try {
                    int run = Integer.parseInt(match.group(1));
                    int attempt = match.group(2) == null ? 0 : Integer.parseInt(match.group(2));
                    if (run > sequence) continue;
                    (attempt == 0 ? runs : attempts).add(new Report(file, name, run, attempt));
                } catch (NumberFormatException malformed) { /* Not a recognized report. */ }
            }
            pruneGroup(context, state, activeRun, now, runs, RUN_LIMIT);
            pruneGroup(context, state, activeRun, now, attempts, ATTEMPT_LIMIT);
        } catch (RuntimeException | LinkageError ignored) {
            // No report retention failure should prevent the long connection from starting.
        }
    }

    private static void pruneGroup(Context context, SharedPreferences state, String activeRun,
            long now, List<Report> reports, int limit) {
        reports.sort(Comparator.comparingInt(Report::run).thenComparingInt(Report::attempt).reversed());
        for (int i = limit; i < reports.size(); i++) {
            Report report = reports.get(i);
            if (!activeRun.equals(state.getString("run_report", ""))) return;
            if (referenced(state, report.name()) || report.file().lastModified() <= 0
                    || now - report.file().lastModified() < GRACE_MS) continue;
            // File name alone is insufficient: retain unknown/in-flight records even when old.
            try {
                SharedPreferences value = context.getSharedPreferences(report.name(), Context.MODE_PRIVATE);
                String result = value.getString("result", "");
                boolean completed = report.attempt() == 0
                        ? RUN_TERMINALS.contains(result) && value.contains("started_elapsed_ms")
                        : "PROCESS_INTERRUPTED".equals(result) && value.getBoolean("recovered_after_process_death", false)
                            || result.startsWith("CN_SESSION_") && value.getBoolean("service_owned", false)
                                && "INDEPENDENT_JCA_RUNTIME_INPUTS".equals(value.getString("profile", ""));
                if (completed && activeRun.equals(state.getString("run_report", ""))
                        && !referenced(state, report.name())) {
                    context.deleteSharedPreferences(report.name());
                }
            } catch (RuntimeException ignored) { /* Unreadable or malformed report stays untouched. */ }
        }
    }

    private static boolean referenced(SharedPreferences state, String name) {
        String current = state.getString("run_report", "");
        String attempt = state.getString("attempt_report", "");
        String successful = state.getString("last_connected_attempt", "");
        // Retain the run that owns either live or last-successful attempt as well.
        return name.equals(current) || name.equals(attempt) || name.equals(successful)
                || attempt.startsWith(name + "_attempt_") || successful.startsWith(name + "_attempt_");
    }
}
