/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.gfx;

import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.culling.ClippingHelper;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.culling.ICamera;

/**
 * Leaves out the particles entirely outside the view: 1.8.9 builds the quad of every particle in
 * the world around the player, including the ones behind the camera.
 *
 * <p>The test is the frame's own view frustum (the camera setupTerrain receives on every frame,
 * with its normalized planes, relative to the same interpolated camera position the particles are
 * drawn from) against a sphere that holds the quad whatever its rotation: twice the particle's half
 * size. A particle that fails it covers no pixel, so the image is the same. Outside a world frame
 * (no camera yet, or a camera that is not a Frustum) nothing is left out. {@code
 * -Dsteinbridge.gfx.particleCull=false} draws them all.
 */
public final class SteinParticleCull {

    private static final boolean ON = SteinGfxOptions.PARTICLE_CULL;

    private static final float[] PLANES = new float[24];
    private static boolean valid;

    /** Particles left out since the last read (the bench and the stats). */
    static long culled;

    private SteinParticleCull() {}

    /** The frame's camera (setupTerrain, every frame of the world). */
    public static void frame(ICamera camera) {
        if (!ON || !(camera instanceof Frustum f)) {
            valid = false;
            return;
        }
        ClippingHelper h = f.clippingHelper;
        for (int i = 0; i < 6; i++) {
            float[] p = h.frustum[i];
            PLANES[i * 4] = p[0];
            PLANES[i * 4 + 1] = p[1];
            PLANES[i * 4 + 2] = p[2];
            PLANES[i * 4 + 3] = p[3];
        }
        valid = true;
    }

    /** The frame ended: the planes belong to it only. */
    static void endFrame() {
        valid = false;
    }

    /**
     * True if the particle quad centred at {@code x, y, z} (relative to the camera) with half size
     * {@code s} lies entirely outside the view.
     */
    static boolean outside(WorldRenderer wr, float x, float y, float z, float s) {
        if (!valid) {
            return false;
        }
        double cx = (double) x + wr.xOffset;
        double cy = (double) y + wr.yOffset;
        double cz = (double) z + wr.zOffset;
        double r = Math.abs((double) s) * 2.0 + 0.01;
        float[] p = PLANES;
        for (int i = 0; i < 24; i += 4) {
            if (p[i] * cx + p[i + 1] * cy + p[i + 2] * cz + p[i + 3] < -r) {
                culled++;
                return true;
            }
        }
        return false;
    }
}
