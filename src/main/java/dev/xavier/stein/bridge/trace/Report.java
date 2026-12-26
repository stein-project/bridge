/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.bridge.trace;

import dev.xavier.stein.bridge.SteinBridge;
import dev.xavier.stein.bridge.core.Log;
import dev.xavier.stein.bridge.core.SteinLog;
import dev.xavier.stein.gfx.SteinGfxOptions;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Date;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * The problem report: one zip a player can send, in {@code logs/reports/}, with what is needed to
 * understand a freeze or a crash — this session's log and the last ones, the newest flight
 * recordings, the launcher's archived logs, options.txt, the list of mods and a summary of the
 * machine. Every text file goes through {@link Redact} on the way in (the user name in paths,
 * e-mails, tokens): the report is sent to other people. Built on its own thread.
 */
public final class Report {

    private static final int SESSIONS = 5;
    private static final int RECORDINGS = 3;
    private static final int LAUNCHER_LOGS = 3;
    private static final long MAX_TEXT = 32L << 20;

    private static volatile boolean building;

    private Report() {}

    public static boolean building() {
        return building;
    }

    /**
     * Builds the report on its own thread and hands the file (null on failure) to {@code done}, on
     * that thread. False when one is already being built.
     */
    public static boolean build(File gameDir, Consumer<File> done) {
        if (building) {
            return false;
        }
        building = true;
        Thread t =
                new Thread(
                        () -> {
                            File out = null;
                            try {
                                out = write(gameDir);
                                Log.info("report", "written: " + Redact.text(out.toString()));
                            } catch (IOException | RuntimeException e) {
                                Log.warn("report", "not written: " + e);
                            } finally {
                                building = false;
                            }
                            done.accept(out);
                        },
                        "stein-report");
        t.setDaemon(true);
        t.start();
        return true;
    }

    private static File write(File gameDir) throws IOException {
        File dir = new File(gameDir, "logs/reports");
        Files.createDirectories(dir.toPath());
        String stamp = new SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.ROOT).format(new Date());
        File out = new File(dir, "stein-report-" + stamp + ".zip");
        File logs = SteinLog.dir();
        try (ZipOutputStream z = new ZipOutputStream(Files.newOutputStream(out.toPath()))) {
            text(z, "system.txt", system(gameDir));
            text(z, "mods.txt", mods(gameDir));
            textFile(z, "options.txt", new File(gameDir, "options.txt"));
            textFile(z, "config/steinloader.json", new File(gameDir, "config/steinloader.json"));
            textFile(z, "stein/latest.log", new File(logs, "latest.log"));
            // the optional subjects of the Stein log (network, performance, render)
            File[] topics = logs.listFiles((d, n) -> n.endsWith(".log") && !n.equals("latest.log"));
            for (File f : topics == null ? new File[0] : topics) {
                textFile(z, "stein/" + f.getName(), f);
            }
            for (File f : newest(logs, ".zip", SESSIONS)) {
                zipped(z, "stein/sessions/" + f.getName() + "/", f);
            }
            for (File f : newest(new File(logs, "jfr"), ".jfr", RECORDINGS)) {
                binary(z, "stein/jfr/" + f.getName(), f);
            }
            File launcher = new File(gameDir, "logs/stein-client");
            for (File f : newest(launcher, ".zip", LAUNCHER_LOGS)) {
                zipped(z, "stein-client/" + f.getName() + "/", f);
            }
            for (File f : newest(launcher, ".log", LAUNCHER_LOGS)) {
                textFile(z, "stein-client/" + f.getName(), f);
            }
            textFile(z, "game/latest.log", new File(gameDir, "logs/latest.log"));
        }
        return out;
    }

    private static String system(File gameDir) {
        Runtime rt = Runtime.getRuntime();
        StringBuilder b = new StringBuilder();
        b.append(SteinBridge.NAME).append(' ').append(SteinBridge.VERSION).append('\n');
        b.append("Java ").append(System.getProperty("java.version"));
        b.append(" (").append(System.getProperty("java.vendor")).append(")\n");
        b.append(System.getProperty("os.name"))
                .append(' ')
                .append(System.getProperty("os.version"));
        b.append(' ').append(System.getProperty("os.arch")).append('\n');
        b.append("cores ").append(rt.availableProcessors());
        b.append(", max memory ").append(rt.maxMemory() >> 20).append(" MB\n");
        b.append("graphics ").append(SteinGfxOptions.VULKAN ? "Vulkan" : "OpenGL").append('\n');
        b.append("flight recording ").append(Flight.running() ? "on" : "off");
        b.append(", hitches this session ").append(Hitches.count()).append('\n');
        b.append("game folder ").append(gameDir.getAbsolutePath()).append('\n');
        return b.toString();
    }

    private static String mods(File gameDir) {
        File[] files = new File(gameDir, "mods").listFiles(File::isFile);
        if (files == null || files.length == 0) {
            return "(no mods folder or no files in it)\n";
        }
        Arrays.sort(files, Comparator.comparing(File::getName));
        StringBuilder b = new StringBuilder();
        for (File f : files) {
            b.append(f.getName()).append("  ").append(f.length()).append(" bytes\n");
        }
        return b.toString();
    }

    private static File[] newest(File dir, String suffix, int count) {
        File[] all = dir.listFiles((d, n) -> n.endsWith(suffix));
        if (all == null) {
            return new File[0];
        }
        Arrays.sort(all, Comparator.comparingLong(File::lastModified).reversed());
        return Arrays.copyOf(all, Math.min(count, all.length));
    }

    private static void text(ZipOutputStream z, String name, String content) throws IOException {
        z.putNextEntry(new ZipEntry(name));
        z.write(Redact.text(content).getBytes(StandardCharsets.UTF_8));
        z.closeEntry();
    }

    private static void textFile(ZipOutputStream z, String name, File f) throws IOException {
        if (!f.isFile() || f.length() > MAX_TEXT) {
            return;
        }
        text(z, name, new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
    }

    private static void binary(ZipOutputStream z, String name, File f) throws IOException {
        z.putNextEntry(new ZipEntry(name));
        Files.copy(f.toPath(), z);
        z.closeEntry();
    }

    /** An archived session: each file in it, the text ones redacted. */
    private static void zipped(ZipOutputStream z, String prefix, File f) throws IOException {
        try (ZipFile in = new ZipFile(f)) {
            var entries = in.entries();
            while (entries.hasMoreElements()) {
                ZipEntry e = entries.nextElement();
                if (e.isDirectory() || e.getSize() > MAX_TEXT) {
                    continue;
                }
                try (InputStream s = in.getInputStream(e)) {
                    byte[] data = s.readAllBytes();
                    if (e.getName().endsWith(".jfr")) {
                        z.putNextEntry(new ZipEntry(prefix + e.getName()));
                        z.write(data);
                        z.closeEntry();
                    } else {
                        text(z, prefix + e.getName(), new String(data, StandardCharsets.UTF_8));
                    }
                }
            }
        } catch (IOException e) {
            text(z, prefix + "UNREADABLE.txt", "could not read " + f.getName() + ": " + e);
        }
    }
}
