/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.bridge.trace;

import dev.xavier.stein.bridge.core.Log;
import dev.xavier.stein.bridge.core.SteinLog;
import dev.xavier.stein.bridge.engine.EngineOptions;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Date;
import java.util.Locale;

/**
 * The diagnostic flight recording: Java's own recorder (JFR) with its light "default" settings
 * (about 1% of the CPU), kept in a ring of the last minutes and written to {@code
 * logs/stein/jfr/<date>-<reason>.jfr} when asked — by the player (the Loader's Log tab), and by
 * itself after a hitch ({@link Hitches}). The file shows what every thread was doing before and
 * during the freeze, garbage collection and locks included, which a log line cannot.
 *
 * <p>It starts and stops with the game running: the recorder is part of the Java the game runs on
 * (a Java without the {@code jdk.jfr} module just has no recording). {@code -Dsteinbridge.jfr=true}
 * (the Stein Client's diagnostic mode) starts it with the game, before the first frame. Saving runs
 * on its own thread: the game never waits for the disk.
 */
public final class Flight {

    /** Started with the game (the Stein Client's diagnostic mode). */
    private static final boolean AT_START = EngineOptions.JFR_AT_START;

    /** Recordings kept in the folder; older ones are deleted. */
    private static final int KEEP = 20;

    /** Hitch recordings per session, and the time between two. */
    private static final int MAX_HITCH_SAVES = 10;

    private static final long BETWEEN_HITCH_SAVES_NS = 60_000_000_000L;

    /**
     * Events the file must not carry, because it is sent to other people: the command line (the
     * game's arguments hold the account's access token), the system properties and environment
     * variables (paths with the user name, anything the machine keeps there) and the list of the
     * computer's processes. None of them helps with a freeze.
     */
    public static final String[] PRIVATE_EVENTS = {
        "jdk.JVMInformation",
        "jdk.InitialSystemProperty",
        "jdk.InitialEnvironmentVariable",
        "jdk.SystemProcess",
    };

    private static final boolean AVAILABLE = ModuleLayer.boot().findModule("jdk.jfr").isPresent();

    private static volatile boolean running;
    private static volatile boolean saving;
    private static volatile File lastSaved;
    private static int hitchSaves;
    private static long hitchSavedAt;

    private Flight() {}

    /** The running Java can record. */
    public static boolean available() {
        return AVAILABLE;
    }

    public static boolean running() {
        return running;
    }

    /** The last recording written, or null. */
    public static File lastSaved() {
        return lastSaved;
    }

    /** At the first frame: the recording the launcher asked for. */
    static void startIfAsked() {
        if (AT_START) {
            start();
        }
    }

    public static synchronized void start() {
        if (running || !AVAILABLE) {
            return;
        }
        String error = Jfr.start();
        if (error != null) {
            Log.warn("flight", "recording not started: " + error);
            return;
        }
        running = true;
        Log.info("flight", "recording (the last minutes are kept, saved in " + dir() + ")");
    }

    public static synchronized void stop() {
        if (!running) {
            return;
        }
        running = false;
        Jfr.stop();
        Log.info("flight", "recording stopped");
    }

    /** Writes the last minutes to a file, on its own thread; false if nothing is recording. */
    public static boolean save(String reason) {
        if (!running || saving) {
            return false;
        }
        saving = true;
        Thread t =
                new Thread(
                        () -> {
                            try {
                                write(reason);
                            } finally {
                                saving = false;
                            }
                        },
                        "stein-flight-save");
        t.setDaemon(true);
        t.start();
        return true;
    }

    /** A hitch ended (the hitch watch's thread): its minutes are saved, spaced out. */
    static void hitch() {
        if (!running || hitchSaves >= MAX_HITCH_SAVES) {
            return;
        }
        long now = System.nanoTime();
        if (hitchSaves > 0 && now - hitchSavedAt < BETWEEN_HITCH_SAVES_NS) {
            return;
        }
        if (save("hitch")) {
            hitchSaves++;
            hitchSavedAt = now;
        }
    }

    private static void write(String reason) {
        File dir = dir();
        if (!dir.isDirectory() && !dir.mkdirs()) {
            Log.warn("flight", "no folder for the recording: " + dir);
            return;
        }
        String stamp = new SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.ROOT).format(new Date());
        File to = new File(dir, stamp + "-" + reason + ".jfr");
        String error = Jfr.dump(to);
        if (error != null) {
            Log.warn("flight", "recording not saved: " + error);
            return;
        }
        lastSaved = to;
        Log.info("flight", "saved " + to.getName() + " (" + (to.length() >> 10) + " KB)");
        prune(dir);
    }

    private static void prune(File dir) {
        File[] all = dir.listFiles((d, n) -> n.endsWith(".jfr"));
        if (all == null || all.length <= KEEP) {
            return;
        }
        Arrays.sort(all, Comparator.comparingLong(File::lastModified).reversed());
        for (int i = KEEP; i < all.length; i++) {
            if (!all[i].delete()) {
                Log.info("flight", "could not delete the old recording " + all[i].getName());
            }
        }
    }

    static File dir() {
        return new File(SteinLog.dir(), "jfr");
    }

    /**
     * Everything that names the recorder, apart: a class that mentions jdk.jfr fails to load on a
     * Java without it, and {@link Flight} must load anyway.
     */
    private static final class Jfr {
        private static jdk.jfr.Recording recording;

        static String start() {
            try {
                jdk.jfr.Recording r =
                        new jdk.jfr.Recording(jdk.jfr.Configuration.getConfiguration("default"));
                r.setName("Stein diagnostics");
                for (String event : PRIVATE_EVENTS) {
                    r.disable(event);
                }
                r.setToDisk(true);
                r.setMaxAge(java.time.Duration.ofMinutes(3));
                r.setMaxSize(200L << 20);
                r.start();
                recording = r;
                return null;
            } catch (java.io.IOException | java.text.ParseException | RuntimeException e) {
                return e.toString();
            }
        }

        static void stop() {
            jdk.jfr.Recording r = recording;
            recording = null;
            if (r != null) {
                try {
                    r.stop();
                } catch (RuntimeException e) {
                    // already stopped (the JVM is closing): closing it below is enough
                }
                r.close();
            }
        }

        static String dump(File to) {
            jdk.jfr.Recording r = recording;
            if (r == null) {
                return "not recording";
            }
            try {
                r.dump(to.toPath());
                return null;
            } catch (java.io.IOException | RuntimeException e) {
                return e.toString();
            }
        }
    }
}
