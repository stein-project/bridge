/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.bridge.bench;

import dev.xavier.stein.bridge.core.Log;
import dev.xavier.stein.bridge.core.Opt;
import dev.xavier.stein.bridge.core.SteinLog;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The benchmark's progress for the Stein Client, in {@code logs/stein/bench-status.json}: the
 * state, the mode, the part being played, the last event, the results of the modes already measured
 * and, at the end, the report. The game reopens itself once per graphics mode and the new process's
 * output goes nowhere, so the launcher that started the run follows this file instead of the
 * console. Rewritten whole (a temporary file moved over it) on each change, so a reader never sees
 * half of it. The results of the earlier modes travel to the reopened game in {@code
 * -Dsteinbridge.bench.results} ({@link BenchModes#relaunch}).
 */
final class BenchStatus {

    /** The property that carries the earlier modes' results: mode:fps:low;mode:fps:low. */
    static final String RESULTS_PROPERTY = "steinbridge.bench.results";

    private static final Map<String, Object> STATUS = new LinkedHashMap<>();
    private static final List<Map<String, Object>> RESULTS = new ArrayList<>();
    private static boolean broken;

    private BenchStatus() {}

    static synchronized void begin(String session, String mode, List<String> modesLeft, int parts) {
        RESULTS.clear();
        for (String r : Opt.text(RESULTS_PROPERTY, "").split(";")) {
            String[] f = r.split(":");
            if (f.length == 3) {
                try {
                    RESULTS.add(result(f[0], Double.parseDouble(f[1]), Double.parseDouble(f[2])));
                } catch (NumberFormatException e) {
                    // a hand-written property: that result is left out
                }
            }
        }
        STATUS.clear();
        STATUS.put("session", session);
        STATUS.put("state", "opening");
        STATUS.put("mode", mode);
        STATUS.put("modesLeft", modesLeft);
        STATUS.put("part", "");
        STATUS.put("partIndex", 0);
        STATUS.put("parts", parts);
        STATUS.put("event", "");
        STATUS.put("report", null);
        STATUS.put("results", RESULTS);
        STATUS.put("pid", ProcessHandle.current().pid());
        write();
    }

    static synchronized void state(String state) {
        if (STATUS.isEmpty()) {
            return;
        }
        STATUS.put("state", state);
        write();
    }

    static synchronized void part(String name, int index, int parts) {
        if (STATUS.isEmpty()) {
            return;
        }
        STATUS.put("state", "running");
        STATUS.put("part", name);
        STATUS.put("partIndex", index);
        STATUS.put("parts", parts);
        write();
    }

    static synchronized void event(String e) {
        if (STATUS.isEmpty()) {
            return;
        }
        STATUS.put("event", e);
        write();
    }

    /** A mode was measured: its average frame rate and 1% low over every part. */
    static synchronized void measured(String mode, List<BenchStats> parts) {
        if (STATUS.isEmpty()) {
            return;
        }
        long frames = 0;
        double seconds = 0;
        List<long[]> all = new ArrayList<>();
        for (BenchStats s : parts) {
            long[] f = s.frameTimes();
            frames += f.length;
            seconds += s.seconds();
            all.add(f);
        }
        if (frames == 0 || seconds <= 0) {
            return;
        }
        long[] merged = new long[(int) frames];
        int at = 0;
        for (long[] f : all) {
            System.arraycopy(f, 0, merged, at, f.length);
            at += f.length;
        }
        Arrays.sort(merged);
        int n = Math.max(1, merged.length / 100);
        double slow = 0;
        for (int i = merged.length - n; i < merged.length; i++) {
            slow += merged[i];
        }
        RESULTS.add(result(mode, frames / seconds, slow == 0 ? 0 : 1e9 * n / slow));
        write();
    }

    /** The run ended: the joined report, or null when there is none. */
    static synchronized void done(File report) {
        if (STATUS.isEmpty()) {
            return;
        }
        STATUS.put("state", report != null ? "done" : "failed");
        STATUS.put("report", report != null ? report.getAbsolutePath() : null);
        write();
    }

    /** The earlier modes' results, for the reopened game's command line. */
    static synchronized String carried() {
        StringBuilder b = new StringBuilder();
        for (Map<String, Object> r : RESULTS) {
            if (b.length() > 0) {
                b.append(';');
            }
            b.append(r.get("mode")).append(':').append(r.get("fps")).append(':');
            b.append(r.get("low1"));
        }
        return b.toString();
    }

    private static Map<String, Object> result(String mode, double fps, double low) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("mode", mode);
        m.put("fps", Math.round(fps * 10) / 10.0);
        m.put("low1", Math.round(low * 10) / 10.0);
        return m;
    }

    private static void write() {
        if (broken) {
            return;
        }
        STATUS.put("time", System.currentTimeMillis());
        try {
            Path dir = SteinLog.dir().toPath();
            Files.createDirectories(dir);
            Path tmp = dir.resolve("bench-status.json.tmp");
            Files.writeString(tmp, BenchJson.write(STATUS), StandardCharsets.UTF_8);
            Files.move(
                    tmp,
                    dir.resolve("bench-status.json"),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException | RuntimeException e) {
            broken = true; // the run goes on without the launcher's view of it
            Log.info("bench", "status file not written: " + e);
        }
    }
}
