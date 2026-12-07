/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.bridge.engine;

import net.minecraft.client.renderer.ViewFrustum;
import net.minecraft.client.renderer.chunk.RenderChunk;
import net.minecraft.util.BlockPos;

import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * What the chunk visibility search reads of each RenderChunk, in arrays indexed like the view
 * frustum's renderChunks: corner, face-to-face visibility, visited mark and render information.
 *
 * <p>The search visits 10 to 13 thousand chunks per run at distance 32, and on the bench at
 * distance 12 it still ran in every tick in which the player moved (and on every frame in which the
 * camera turns), costing half a millisecond in the frames that also run the tick: the slowest 1%.
 * Most of that was the processor waiting for memory, one RenderChunk after another, each allocated
 * somewhere else in the heap. A RenderChunk keeps its slot in the view frustum for as long as the
 * frustum lives, and the values only change in setPosition, setCompiledChunk and stopCompileTask,
 * which queue the chunk here (from any thread); the render thread brings the queued slots up to
 * date before each search, reading the chunk the same way the search used to. The visited mark is
 * the search's own: the game's frameIndex was only read by the search. {@code
 * -Dsteinbridge.opt.objectBfs=true} searches over the RenderChunks, as before.
 */
public final class ChunkSoA {

    static final boolean OFF = EngineOptions.OBJECT_BFS;

    private static final ConcurrentLinkedQueue<RenderChunk> CHANGED = new ConcurrentLinkedQueue<>();

    /** The view frustum's chunks the arrays describe (null before the first search). */
    private static RenderChunk[] chunks;

    private static int cx;
    private static int cy;
    private static int cz;

    // Per slot (render thread).
    static int[] x = new int[0];
    static int[] y = new int[0];
    static int[] z = new int[0];
    static long[] vis = new long[0];

    /**
     * The view frustum indices of the chunk's position, as getRenderChunkOffset computes them for a
     * position: bucket(x) mod countX, bucket(y), bucket(z) mod countZ. A neighbour is one away on
     * an axis (bucket(x + 16) = bucket(x) + 1), so the search steps without dividing.
     */
    static int[] ix = new int[0];

    static int[] iy = new int[0];
    static int[] iz = new int[0];
    static int[] frame = new int[0];
    static Object[] info = new Object[0];

    /** Slots refreshed from the queue, and whole rebuilds (the terrain watchdog). */
    static long refreshed;

    static long rebuilds;

    private ChunkSoA() {}

    /** The chunk's position or compilation changed (any thread). */
    static void changed(Object rc) {
        if (!OFF && chunks != null) {
            CHANGED.add((RenderChunk) rc);
        }
    }

    /** Brings the arrays up to the view frustum, before a search (render thread). */
    static void sync(ViewFrustum vf) {
        RenderChunk[] c = vf.renderChunks;
        if (c != chunks
                || vf.countChunksX != cx
                || vf.countChunksY != cy
                || vf.countChunksZ != cz) {
            rebuild(vf);
            return;
        }
        RenderChunk rc;
        while ((rc = CHANGED.poll()) != null) {
            int i = index(rc);
            if (i < 0) {
                rebuild(vf);
                return;
            }
            read(i, rc);
            refreshed++;
        }
    }

    /** The chunk's slot, or -1 if it is not one of the view frustum's. */
    static int index(RenderChunk rc) {
        BlockPos p = rc.position;
        int j = BlockMath.bucket(p.y);
        if (j >= 0 && j < cy) {
            int i = Math.floorMod(BlockMath.bucket(p.x), cx);
            int k = Math.floorMod(BlockMath.bucket(p.z), cz);
            int s = (k * cy + j) * cx + i;
            if (chunks[s] == rc) {
                return s;
            }
        }
        RenderChunk[] c = chunks;
        for (int s = 0; s < c.length; s++) {
            if (c[s] == rc) {
                return s;
            }
        }
        return -1;
    }

    private static void rebuild(ViewFrustum vf) {
        // Cleared first: a chunk that changes while the arrays are read stays queued.
        CHANGED.clear();
        RenderChunk[] c = vf.renderChunks;
        int n = c.length;
        if (x.length != n) {
            x = new int[n];
            y = new int[n];
            z = new int[n];
            vis = new long[n];
            ix = new int[n];
            iy = new int[n];
            iz = new int[n];
            frame = new int[n];
            info = new Object[n];
        }
        cx = vf.countChunksX;
        cy = vf.countChunksY;
        cz = vf.countChunksZ;
        for (int i = 0; i < n; i++) {
            RenderChunk rc = c[i];
            frame[i] = rc == null ? 0 : rc.frameIndex;
            info[i] = rc == null ? null : ChunkGraph.RC_INFO.get(rc);
            if (rc != null) {
                read(i, rc);
            }
        }
        chunks = c;
        cx = vf.countChunksX;
        cy = vf.countChunksY;
        cz = vf.countChunksZ;
        rebuilds++;
    }

    private static void read(int i, RenderChunk rc) {
        BlockPos p = rc.position;
        x[i] = p.x;
        y[i] = p.y;
        z[i] = p.z;
        ix[i] = Math.floorMod(BlockMath.bucket(p.x), cx);
        iy[i] = BlockMath.bucket(p.y);
        iz[i] = Math.floorMod(BlockMath.bucket(p.z), cz);
        vis[i] = ChunkVisibility.of(rc);
    }

    /** In place of RenderChunk.setPosition (ViewFrustum and the RenderChunk's constructor). */
    public static void setPosition(Object rc, Object pos) {
        ((RenderChunk) rc).setPosition((BlockPos) pos);
        changed(rc);
    }
}
