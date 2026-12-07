/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.bridge.engine;

/**
 * The priorities of the threads a frame waits for, over the ones that only build chunks.
 *
 * <p>Every thread of the game ran at the same priority: the render thread, the pose workers it
 * waits for in the middle of the frame, and the chunk builders (half the cores, plus the game's).
 * With more runnable threads than cores (the integrated server, the network, the garbage collector
 * and the compiler join them), the system could take a pose worker off its core for a whole time
 * slice (about 15 ms on Windows) while the render thread spun waiting for it: one late frame. The
 * render thread and the pose workers now run a step above normal and the chunk builders a step
 * below, so the builders take the cores the frame leaves free; a chunk built a little later is
 * never a late frame. Windows applies the priorities; on Linux and macOS Java ignores them. {@code
 * -Dsteinbridge.opt.vanillaThreadPriorities=true} leaves every thread at the normal priority.
 */
public final class ThreadPriorities {

    private static final boolean VANILLA = EngineOptions.VANILLA_THREAD_PRIORITIES;

    /** The render thread and the threads it waits for within a frame. */
    public static final int FRAME = Thread.NORM_PRIORITY + 1;

    /** Threads whose work may wait (chunk builders). */
    public static final int BACKGROUND = Thread.NORM_PRIORITY - 1;

    private ThreadPriorities() {}

    /** The render thread, once the window exists. */
    public static void renderThread() {
        set(Thread.currentThread(), FRAME);
    }

    /** A thread the render thread waits for within a frame (the pose workers). */
    public static void frameWorker(Thread t) {
        set(t, FRAME);
    }

    /**
     * Before each task a chunk builder takes (getNextChunkUpdate in ChunkRenderWorker.run): its own
     * thread, whichever factory made it.
     */
    public static void chunkWorker() {
        Thread t = Thread.currentThread();
        if (!VANILLA && t.getPriority() != BACKGROUND) {
            t.setPriority(BACKGROUND);
        }
    }

    private static void set(Thread t, int priority) {
        if (!VANILLA) {
            t.setPriority(priority);
        }
    }
}
