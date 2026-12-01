/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.gfx;

import dev.xavier.stein.bridge.core.Log;

import java.util.Arrays;

/**
 * The model parts' geometry on the GPU (step C1 of the renderer).
 *
 * <p>The geometry of each part (head, arm, leg...), captured when the game builds its display list,
 * is uploaded <b>once</b> to a fixed buffer on the card, already as triangles; the deferred
 * entities ({@link SteinEntityDeferred}) and the players' pose draw the parts from it, with only
 * the part's matrix and the texture matrix (the enchantment glint) written per frame.
 */
public final class SteinModelInstancer {

    private static final int VERTEX_FLOATS = 8; // position 3, texture 2, normal 3
    static final int VERTEX_BYTES = VERTEX_FLOATS * 4;

    private static final int[] QUAD_TO_TRIANGLES = {0, 1, 2, 0, 2, 3};
    private static final long GEOMETRY_BYTES = 64L << 20;

    private static boolean initDone;

    /** The fixed geometry on the card exists. */
    private static boolean geometryReady;

    private static SteinBuffer geometry;

    /** Bytes already written to the fixed geometry buffer (the next chunk goes from here). */
    private static long geometryUsed;

    /**
     * Per display list: the first vertex and how many (in triangles), in the fixed buffer; count 0
     * = not registered.
     */
    private static int[] firstVertexOf = new int[8192];

    private static int[] vertexCountOf = new int[8192];

    private SteinModelInstancer() {}

    // ---- startup ----

    private static void ready() {
        if (initDone) {
            return;
        }
        initDone = true;
        geometry =
                SteinDevice.get()
                        .createBuffer(
                                new SteinBuffer.Desc(
                                        "models",
                                        GEOMETRY_BYTES,
                                        SteinBuffer.Memory.GPU,
                                        SteinBuffer.Usage.VERTEX));
        geometryReady = true;
        Log.info("gfx", "model parts: fixed geometry on the GPU");
    }

    // ---- capture (when the game builds the part's display list) ----

    /** The geometry of a part, in quads (8 floats per vertex): uploaded once, as triangles. */
    public static void register(int list, float[] quads) {
        if (list <= 0) {
            return;
        }
        ready();
        if (!geometryReady) {
            return;
        }
        int verts = quads.length / VERTEX_FLOATS;
        if (verts % 4 != 0) {
            return;
        }
        int quadsCount = verts / 4;
        float[] tris = new float[quadsCount * 6 * VERTEX_FLOATS];
        int k = 0;
        for (int q = 0; q < quadsCount; q++) {
            for (int corner : QUAD_TO_TRIANGLES) {
                System.arraycopy(quads, (q * 4 + corner) * VERTEX_FLOATS, tris, k, VERTEX_FLOATS);
                k += VERTEX_FLOATS;
            }
        }
        long bytes = (long) tris.length * 4;
        if (geometryUsed + bytes > geometry.size()) {
            return; // fixed buffer full: the part goes through the game's path
        }
        long at = geometryUsed;
        geometry.upload(at, tris, tris.length);
        geometryUsed += bytes;
        if (list >= firstVertexOf.length) {
            int n = Math.max(list + 1, firstVertexOf.length * 2);
            firstVertexOf = Arrays.copyOf(firstVertexOf, n);
            vertexCountOf = Arrays.copyOf(vertexCountOf, n);
        }
        firstVertexOf[list] = (int) (at / VERTEX_BYTES);
        vertexCountOf[list] = quadsCount * 6;
    }

    // ---- draw ----

    /** Does the display list already have its geometry on the card? */
    public static boolean has(int list) {
        return geometryReady && list > 0 && list < vertexCountOf.length && vertexCountOf[list] != 0;
    }

    /** Is the parts' geometry on the card (the deferred renderer draws from it)? */
    public static boolean geometryReady() {
        ready();
        return geometryReady;
    }

    /** The fixed buffer with the parts' geometry (for {@link SteinEntityDeferred}). */
    static SteinBuffer geometry() {
        return geometry;
    }

    static int firstVertex(int list) {
        return firstVertexOf[list];
    }

    static int vertexCount(int list) {
        return vertexCountOf[list];
    }
}
