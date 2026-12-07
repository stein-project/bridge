/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.gfx.vk;

import dev.xavier.stein.bridge.core.Log;

/**
 * Saves the pipeline cache during the session, on a background thread, once pipelines compiled
 * since the last save and none compiled for {@link #QUIET_NS}.
 *
 * <p>The cache was only written when the game closed normally: a crash, a closed launcher or a
 * killed process threw away every pipeline compiled in the session, and the next one compiled them
 * again on the render thread, each one a hitch the first time a state appears (an explosion, a new
 * menu). Getting the cache's data is safe beside pipeline creation (the cache synchronizes itself),
 * so the copy and the write happen off the render thread; the frame only checks two fields.
 */
final class SteinVkCacheSave {

    /** No new pipeline for this long before a save: a burst of compiles saves once. */
    static final long QUIET_NS = 5_000_000_000L;

    private int compiled;
    private long lastCompile;
    private Thread running;

    /** A pipeline was compiled (render thread). */
    void compiled() {
        compiled++;
        lastCompile = System.nanoTime();
    }

    /** End of a frame (render thread): starts a save when one is due and none is running. */
    void frame(SteinVkDevice device) {
        if (compiled == 0 || System.nanoTime() - lastCompile < QUIET_NS) {
            return;
        }
        Thread t = running;
        if (t != null && t.isAlive()) {
            return;
        }
        int n = compiled;
        compiled = 0;
        t =
                new Thread(
                        () -> {
                            long t0 = System.nanoTime();
                            device.savePipelineCacheNow();
                            Log.info(
                                    "gfx",
                                    "vulkan: pipeline cache saved (%d new pipeline(s), %.1f ms)",
                                    n,
                                    (System.nanoTime() - t0) / 1e6);
                        },
                        "Stein pipeline cache");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        running = t;
        t.start();
    }

    /** Waits for a save that is running (before the device saves at the close or goes away). */
    void finish() {
        Thread t = running;
        if (t == null) {
            return;
        }
        try {
            t.join(10_000L);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        running = null;
    }
}
