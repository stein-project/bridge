/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.bridge.trace;

import dev.xavier.stein.bridge.core.Log;
import dev.xavier.stein.bridge.engine.EngineOptions;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiDownloadTerrain;

import java.lang.management.ManagementFactory;
import java.util.concurrent.locks.LockSupport;

/**
 * The short-hitch watch: a frame that takes longer than {@link #HITCH_MS} in a world (the screen
 * freezes for a moment and comes back) gets one line in the session log, with how long it lasted,
 * how much of it was garbage collection, what the renderer created meanwhile ({@link
 * TraceCounters}) and where the game thread was.
 *
 * <p>Player report (19/12/2026): at more than 1000 fps the screen froze for less than a second
 * without the frame rate dropping first, and came back at 900. The watchdog only looks at frames
 * that stop for 2 s and the per-second beat only shows averages, so nothing in the logs told such a
 * freeze apart. Here a daemon thread looks at the age of the last frame every 25 ms; once it passes
 * the limit it takes the game thread's stack (the place it is stuck in, while it is stuck), and
 * when the next frame arrives the line is written with the length. The game thread only stores a
 * time per frame.
 *
 * <p>With the flight recording on ({@link Flight}), every hitch also saves the last minutes of it
 * (spaced out). {@code -Dsteinbridge.watchdog.hitchMs} (default 100; 0 turns the watch off) changes
 * the limit.
 */
public final class Hitches {

    /** A frame longer than this, in a world, is a hitch. */
    static final long HITCH_MS = EngineOptions.WATCHDOG_HITCH_MS;

    private static final long HITCH_NS = HITCH_MS * 1_000_000L;

    /** How often the watch looks at the last frame. */
    private static final long LOOK_NS = 25_000_000L;

    /** Hitches whose stack goes to the log; after them, only the line. */
    private static final int MAX_STACKS = 30;

    /** Enough of the stack to see where the thread is. */
    private static final int STACK_LINES = 22;

    private static volatile long frameAt;
    private static volatile Thread gameThread;

    /** The frame time the watch found stuck (0 = none), and what it took then. */
    private static volatile long stuckFrame;

    private static StackTraceElement[] stuckStack;
    private static long stuckGc;
    private static long stuckPipelines;
    private static long stuckTextures;

    /** A hitch the game thread came out of: its length in ns; 0 = none. */
    private static volatile long ended;

    /** The longest frame of the last whole second, and of the current one (ns). */
    private static volatile long worstLastSecond;

    private static long worstNow;
    private static long secondAt;

    private static volatile int count;
    private static int stacks;
    private static volatile boolean started;
    private static volatile boolean broken;

    private Hitches() {}

    /** Hitches in this session. */
    public static int count() {
        return count;
    }

    /** The longest frame of the last second, in ms. */
    public static float worstMs() {
        return worstLastSecond / 1e6F;
    }

    /** The end of every frame (game thread): only times are stored here. */
    public static void frame(long now) {
        long last = frameAt;
        frameAt = now;
        if (!started) {
            start();
            return;
        }
        long gap = now - last;
        if (gap > worstNow) {
            worstNow = gap;
        }
        if (now - secondAt >= 1_000_000_000L) {
            worstLastSecond = worstNow;
            worstNow = 0L;
            secondAt = now;
        }
        if (stuckFrame == last && last != 0L) {
            ended = gap; // the watch saw this frame stuck: it writes the line
        }
    }

    private static synchronized void start() {
        if (started) {
            return;
        }
        started = true;
        gameThread = Thread.currentThread();
        secondAt = System.nanoTime();
        Flight.startIfAsked();
        if (HITCH_NS <= 0L) {
            return;
        }
        Thread t = new Thread(Hitches::run, "stein-hitches");
        t.setDaemon(true);
        t.start();
    }

    private static void run() {
        while (!broken) {
            LockSupport.parkNanos(LOOK_NS);
            try {
                look(System.nanoTime());
            } catch (Throwable e) {
                broken = true; // the watch exists to find problems, never to cause one
                Log.info("watchdog", "the hitch watch stopped: " + e);
            }
        }
    }

    private static void look(long now) {
        long length = ended;
        if (length != 0L) {
            ended = 0L;
            stuckFrame = 0L;
            report(length);
            return;
        }
        long last = frameAt;
        if (stuckFrame != 0L || last == 0L || now - last < HITCH_NS || !inWorld()) {
            return;
        }
        Thread game = gameThread;
        stuckStack = stacks < MAX_STACKS && game != null ? game.getStackTrace() : null;
        stuckGc = gcMillis();
        stuckPipelines = TraceCounters.pipelines();
        stuckTextures = TraceCounters.textures();
        stuckFrame = last;
        long after = frameAt;
        if (after != last && ended == 0L) {
            ended = after - last; // the frame ended while the stack was taken: frame() missed it
        }
    }

    private static void report(long length) {
        count++;
        long gc = gcMillis() - stuckGc;
        StringBuilder b = new StringBuilder(160);
        b.append("hitch ").append(length / 1_000_000L).append(" ms");
        b.append(" | garbage collection ").append(gc).append(" ms of it");
        long pipelines = TraceCounters.pipelines() - stuckPipelines;
        long textures = TraceCounters.textures() - stuckTextures;
        b.append(" | new pipelines ").append(pipelines).append(", new textures ").append(textures);
        b.append(" | ").append(Memory.line());
        b.append(" | hitches in the session: ").append(count);
        Log.info("watchdog", b.toString());
        StackTraceElement[] stack = stuckStack;
        stuckStack = null;
        if (stack != null) {
            stacks++;
            Log.info("watchdog", "  the game thread, " + HITCH_MS + " ms into it:");
            for (int i = 0; i < stack.length && i < STACK_LINES; i++) {
                Log.info("watchdog", "    at " + stack[i]);
            }
        }
        Flight.hitch();
    }

    /** In a world, past the terrain loading screen: joining a world is not a hitch. */
    private static boolean inWorld() {
        Minecraft mc = Minecraft.getMinecraft();
        return mc != null
                && mc.theWorld != null
                && mc.thePlayer != null
                && !(mc.currentScreen instanceof GuiDownloadTerrain);
    }

    static long gcMillis() {
        long total = 0;
        for (var b : ManagementFactory.getGarbageCollectorMXBeans()) {
            total += Math.max(0L, b.getCollectionTime());
        }
        return total;
    }
}
