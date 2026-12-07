/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.gfx;

import org.lwjgl.system.MemoryUtil;

/**
 * A chunk layer's vertices already in the terrain's format, made by the chunk build thread before
 * it hands the layer over for upload.
 *
 * <p>The conversion from the game's 28-byte vertex to Stein's 16 bytes (and the sorting of the
 * cutout faces that need no alpha test) ran in the upload, on the render thread: per vertex of
 * every chunk that arrives, which on a join, a teleport or a fast flight is a burst of frames. The
 * build thread now converts right after finishing the layer, into this buffer kept with the layer's
 * WorldRenderer; the upload copies it as it is. The WorldRenderer belongs to that build until its
 * upload has run (the game frees its builder afterwards), so nothing else writes the buffer in
 * between, and the upload task's queue orders the build thread's writes before the render thread's
 * reads. The bytes are the ones the render thread would have made. {@code
 * -Dsteinbridge.gfx.terrainPrep=false} converts in the upload, as before.
 */
final class SteinTerrainPrep {

    static final boolean ON = SteinGfxOptions.TERRAIN_PREP;

    private long address;
    private int capacity;

    /** What the buffer holds: the source it was made from, its vertices and opaque ones. */
    long source;

    int count;
    int opaque;
    int layer;

    /** Ready for the upload (set by the build thread, cleared when the upload took it). */
    boolean ready;

    /** Per quad of the layer: 1 = opaque (the classification of this thread's layer). */
    private byte[] marks = new byte[0];

    /** The buffer for {@code vertices} of the terrain's format. */
    long reserve(int vertices) {
        long bytes = (long) vertices * SteinTerrain.VERTEX;
        if (bytes > capacity) {
            long size = Math.max(bytes, (long) capacity * 2);
            address =
                    address == 0L
                            ? MemoryUtil.nmemAlloc(size)
                            : MemoryUtil.nmemRealloc(address, size);
            if (address == 0L) {
                capacity = 0;
                throw new OutOfMemoryError("terrain: no memory for a chunk's vertices");
            }
            capacity = (int) size;
        }
        return address;
    }

    long address() {
        return address;
    }

    /** The quad marks for {@code quads} quads. */
    byte[] marks(int quads) {
        if (marks.length < quads) {
            marks = new byte[Math.max(quads, marks.length * 2)];
        }
        return marks;
    }
}
