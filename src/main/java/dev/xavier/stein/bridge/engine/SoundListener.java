/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.bridge.engine;

import paulscode.sound.SoundSystem;

/**
 * The sound listener's position and orientation, handed to the sound system only when they change
 * and at most every {@link #INTERVAL_NS}.
 *
 * <p>SoundManager.setListener runs on every rendered frame and sends both, changed or not. Each
 * call queues a command and interrupts the sound system's command thread, which wakes up by
 * throwing an InterruptedException out of its sleep (a stack trace each time: 260 a second on the
 * bench) while holding the lock the game thread takes for every sound call. The sound mixes in
 * blocks of 10 to 20 ms and only the latest listener matters when a block is mixed, so a listener
 * sent at most 250 times a second sounds the same, and a still one is not sent at all. The newest
 * value is always sent eventually: the next frame after the interval sends what changed since the
 * last one sent. {@code -Dsteinbridge.opt.vanillaSoundListener=true} sends every frame, as 1.8.9.
 */
public final class SoundListener {

    private static final boolean VANILLA = EngineOptions.VANILLA_SOUND_LISTENER;

    /** At most one update of each kind in this time. */
    static final long INTERVAL_NS = 4_000_000L;

    // The last values sent (game thread only), and the sound system they went to: a new system (a
    // resource reload) starts with its own listener, so the next values go to it at once.
    private static Object positionTo;
    private static Object orientationTo;
    private static float px;
    private static float py;
    private static float pz;
    private static long positionAt;
    private static float lx;
    private static float ly;
    private static float lz;
    private static float ux;
    private static float uy;
    private static float uz;
    private static long orientationAt;

    private SoundListener() {}

    /** In place of the sound system's setListenerPosition in SoundManager.setListener. */
    public static void position(Object system, float x, float y, float z) {
        if (!VANILLA) {
            if (system == positionTo && x == px && y == py && z == pz) {
                return;
            }
            long now = System.nanoTime();
            if (system == positionTo && now - positionAt < INTERVAL_NS) {
                return;
            }
            positionTo = system;
            positionAt = now;
            px = x;
            py = y;
            pz = z;
        }
        ((SoundSystem) system).setListenerPosition(x, y, z);
    }

    /** In place of the sound system's setListenerOrientation in SoundManager.setListener. */
    public static void orientation(
            Object system, float lookX, float lookY, float lookZ, float upX, float upY, float upZ) {
        if (!VANILLA) {
            if (system == orientationTo
                    && lookX == lx
                    && lookY == ly
                    && lookZ == lz
                    && upX == ux
                    && upY == uy
                    && upZ == uz) {
                return;
            }
            long now = System.nanoTime();
            if (system == orientationTo && now - orientationAt < INTERVAL_NS) {
                return;
            }
            orientationTo = system;
            orientationAt = now;
            lx = lookX;
            ly = lookY;
            lz = lookZ;
            ux = upX;
            uy = upY;
            uz = upZ;
        }
        ((SoundSystem) system).setListenerOrientation(lookX, lookY, lookZ, upX, upY, upZ);
    }
}
