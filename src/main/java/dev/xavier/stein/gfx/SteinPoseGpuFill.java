/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.gfx;

import static dev.xavier.stein.gfx.SteinPlayerPoseCompute.*;
import static dev.xavier.stein.gfx.SteinPlayerPoseJobs.*;
import static dev.xavier.stein.gfx.SteinPlayerPoseModels.*;

import dev.xavier.stein.bridge.core.Log;

import org.lwjgl.system.MemoryUtil;

import java.util.Arrays;

/**
 * The players' input to the pose compute shader, written by the pose threads: the game thread only
 * reserves.
 *
 * <p>With the pose on the GPU the game thread still read each player and wrote its record, its
 * states and their entries one after another: 9% of the render thread with 400 players. What has an
 * order is cheap and stays on the game thread, in the order it had: the player and state indices,
 * the command slots of each state's group (the draw order) and the entries' ranges. The rest only
 * reads the entity and the job (fields nobody writes during the frame) and writes the reserved
 * records, so the pose threads share it, as they share the pose on the CPU. The records are the
 * same bytes in the same places. Off by default ({@code -Dsteinbridge.gfx.parallelPoseFill=true}
 * turns it on): on the bench it tied at best, a microsecond of writing per item being too little to
 * hand to other threads.
 */
final class SteinPoseGpuFill {

    static final boolean ON = SteinGfxOptions.PARALLEL_POSE_FILL;

    private SteinPoseGpuFill() {}

    // ---- the reservations of the current piece (game thread) ----

    /** Player records to write: the job and the reserved index. */
    private static int[] pJob = new int[256];

    private static int[] pIndex = new int[256];
    private static int pN;

    /** State records: job, state, plan range [k, end), slot, record and first entry, first. */
    private static int[] sJob = new int[1024];

    private static int[] sSt = new int[1024];
    private static int[] sK = new int[1024];
    private static int[] sEnd = new int[1024];
    private static long[] sSlot = new long[1024];
    private static int[] sState = new int[1024];
    private static int[] sEntry = new int[1024];
    private static int[] sFirst = new int[1024];
    private static int[] sPlayer = new int[1024];
    private static int sN;

    /** Starts a piece of the drain. */
    static void begin() {
        pN = 0;
        sN = 0;
    }

    /**
     * Reserves player {@code j}'s record ({@code which} not BLENDED) and its states of {@code
     * which}, in the order {@link SteinPlayerPose}'s serial path wrote them; returns the player
     * index.
     */
    static int reserve(int j, int first, int which, int knownPlayer) {
        int player = knownPlayer;
        if (which != SteinPlayerPoseOrder.BLENDED) {
            player = SteinPoseGpu.reservePlayers(1);
            if (pN == pJob.length) {
                pJob = Arrays.copyOf(pJob, pN * 2);
                pIndex = Arrays.copyOf(pIndex, pN * 2);
            }
            pJob[pN] = j;
            pIndex[pN] = player;
            pN++;
        }
        int at = jPlanAt[j];
        int len = jPlanLen[j];
        int s0 = j * STATES;
        int k = 0;
        while (k < len) {
            int st = plan[(at + k) * 2 + 1];
            int end = k + 1;
            while (end < len && plan[(at + end) * 2 + 1] == st) {
                end++;
            }
            if (which != SteinPlayerPoseOrder.ALL
                    && SteinPlayerPoseOrder.blended(jKey[s0 + st])
                            != (which == SteinPlayerPoseOrder.BLENDED)) {
                k = end;
                continue;
            }
            if (sN == sJob.length) {
                growStates();
            }
            sJob[sN] = j;
            sSt[sN] = st;
            sK[sN] = k;
            sEnd[sN] = end;
            sSlot[sN] = SteinEntityDeferred.poseSlots(jKey[s0 + st], end - k);
            sState[sN] = SteinPoseGpu.reserveStates(1);
            sEntry[sN] = SteinPoseGpu.reserveEntries(end - k);
            sFirst[sN] = first;
            sPlayer[sN] = player;
            sN++;
            k = end;
        }
        return player;
    }

    private static void growStates() {
        int c = sN * 2;
        sJob = Arrays.copyOf(sJob, c);
        sSt = Arrays.copyOf(sSt, c);
        sK = Arrays.copyOf(sK, c);
        sEnd = Arrays.copyOf(sEnd, c);
        sSlot = Arrays.copyOf(sSlot, c);
        sState = Arrays.copyOf(sState, c);
        sEntry = Arrays.copyOf(sEntry, c);
        sFirst = Arrays.copyOf(sFirst, c);
        sPlayer = Arrays.copyOf(sPlayer, c);
    }

    // ---- the writing (pose threads and the game thread) ----

    /**
     * Items per task: one item is about a microsecond, so a task per item spent more on handing
     * them out (and on threads writing neighbouring records) than on the writing.
     */
    private static final int CHUNK = 64;

    private static int fillN;

    /** Chunk c: items [c * CHUNK, min(n, (c + 1) * CHUNK)) (below pN players, then states). */
    private static final SteinPoseWorkers.Task FILL =
            (c, worker) -> {
                Throwable first = null;
                for (int i = c * CHUNK, e = Math.min(fillN, i + CHUNK); i < e; i++) {
                    try {
                        fill(i, worker);
                    } catch (Throwable t) {
                        if (first == null) {
                            first = t; // the chunk's other items are still written
                        }
                    }
                }
                if (first != null) {
                    throw first;
                }
            };

    /** Writes everything reserved in the piece; returns the first error, or null. */
    static Throwable write() {
        int n = pN + sN;
        if (n == 0) {
            return null;
        }
        if (n >= 2 * CHUNK && SteinPoseWorkers.count() > 0) {
            fillN = n;
            Throwable e = SteinPoseWorkers.run(FILL, 0, (n + CHUNK - 1) / CHUNK);
            if (CHECK && e == null) {
                check(n);
            }
            return e;
        }
        Throwable first = null;
        for (int i = 0; i < n; i++) {
            try {
                fill(i, 0);
            } catch (Throwable e) {
                if (first == null) {
                    first = e;
                }
            }
        }
        return first;
    }

    private static final boolean CHECK = SteinGfxOptions.POSE_FILL_CHECK;
    private static long checkedPieces;
    private static long mismatchedPieces;
    private static long checkReport = System.nanoTime();

    /**
     * The check: copies what the threads wrote, writes it all again on this thread and compares the
     * bytes; a difference is a race between the threads.
     */
    private static void check(int n) {
        long[] sp = SteinPoseGpu.spans();
        byte[][] copy = new byte[3][];
        for (int k = 0; k < 3; k++) {
            copy[k] = new byte[(int) sp[k * 2 + 1]];
            MemoryUtil.memByteBuffer(sp[k * 2], copy[k].length).get(copy[k]);
        }
        for (int i = 0; i < n; i++) {
            fill(i, 0);
        }
        boolean same = true;
        for (int k = 0; k < 3 && same; k++) {
            byte[] now = new byte[copy[k].length];
            MemoryUtil.memByteBuffer(sp[k * 2], now.length).get(now);
            same = Arrays.equals(now, copy[k]);
        }
        checkedPieces++;
        if (!same) {
            mismatchedPieces++;
        }
        if (System.nanoTime() - checkReport > 5_000_000_000L) {
            checkReport = System.nanoTime();
            Log.info(
                    "gfx",
                    "pose fill check: %d pieces, %d with a difference",
                    checkedPieces,
                    mismatchedPieces);
        }
    }

    private static void fill(int i, int worker) {
        if (i < pN) {
            int index = pIndex[i];
            try {
                record(pJob[i], index, scratch[worker]);
            } catch (Throwable e) {
                SteinPoseGpu.playerEmpty(index); // the player is not in this frame
                throw e;
            }
        } else {
            state(i - pN);
        }
    }

    /** Player {@code j}'s record at {@code index}: what gpuRecord wrote, from the job. */
    private static void record(int j, int index, Scratch w) {
        float[] a = w.args;
        args(jEntity[j], jMount[j], jPt[j], a);
        float[] r = w.mats; // the first 16 floats: the root (the pose's own matrices are unused)
        boolean held = jHeld[j] == H_OURS;
        root(j, a[A_BODY], r, held ? w.root0 : null);
        int flags =
                (jModel[j * 4] != 0 ? 1 : 0)
                        | ((jStates[j] & S_RIDING) != 0 ? 2 : 0)
                        | (jModel[j * 4 + 3] != 0 ? 4 : 0)
                        | (jModel[j * 4 + 1] & 255) << 8
                        | (jModel[j * 4 + 2] & 255) << 16;
        SteinPoseGpu.playerAt(
                index,
                r,
                a[A_YAW],
                a[A_PITCH],
                a[A_AGE],
                a[A_AMOUNT],
                a[A_LIMB],
                a[A_SWING],
                flags,
                jInfo[j] * 3,
                held ? w.root0 : null,
                held ? jHeldEntry[j].xform : null,
                held ? jItemFlags[j] : 0);
    }

    /** State reservation {@code s}: its record, entries and batch shadow. */
    private static void state(int s) {
        int j = sJob[s];
        int st = sSt[s];
        int k = sK[s];
        int end = sEnd[s];
        long slot = sSlot[s];
        int first = sFirst[s];
        int at = jPlanAt[j];
        int s0 = j * STATES;
        boolean item = st >= ST_ITEM;
        int itemFirst = item ? jHeldEntry[j].first[st - ST_ITEM] : -1;
        int itemVerts = item ? jHeldEntry[j].verts[st - ST_ITEM] : 0;
        int state = sState[s];
        SteinPoseGpu.stateAt(
                state,
                sPlayer[s],
                slot,
                sEntry[s],
                first + k,
                jState,
                (s0 + st) * REST,
                itemFirst,
                itemVerts);
        int entry = sEntry[s];
        for (int q = k; q < end; q++) {
            int part = plan[(at + q) * 2];
            if (SteinEntityBatch.ON) {
                int list = item ? 0 : infos[jInfo[j]].models[part >>> 4].list[part & 15];
                SteinEntityDeferred.poseShadow(
                        slot,
                        q - k,
                        item ? itemVerts : SteinModelInstancer.vertexCount(list),
                        item ? itemFirst : SteinModelInstancer.firstVertex(list),
                        first + q);
            }
            SteinPoseGpu.entryAt(entry++, state, part);
        }
    }
}
