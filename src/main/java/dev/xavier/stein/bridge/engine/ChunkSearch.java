/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.bridge.engine;

import dev.xavier.stein.bridge.core.Log;

import net.minecraft.client.renderer.RenderGlobal;
import net.minecraft.client.renderer.ViewFrustum;
import net.minecraft.client.renderer.chunk.RenderChunk;
import net.minecraft.client.renderer.culling.ICamera;
import net.minecraft.entity.Entity;
import net.minecraft.util.BlockPos;
import net.minecraft.util.EnumFacing;

import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.Set;

/**
 * The whole chunk visibility search (the setupTerrain loop) over arrays, with one reusable
 * ContainerLocalRenderInformation per chunk. See {@link ChunkGraph} for the switches.
 */
final class ChunkSearch {
    // ---- whole search ----
    //
    // The setupTerrain search loop (while (!queue.isEmpty()) {...}) creates, per visited chunk, a
    // ContainerLocalRenderInformation, an EnumSet with the origin faces (the parent's copy plus
    // one), a LinkedList node and the EnumFacing.values() array. Here the loop is the same —
    // queue in the same order, the same tests in the same order and with the same short-circuits,
    // the same visited marking —, with the queue in an array, the origin faces in a byte and one
    // ContainerLocalRenderInformation per chunk, reused between searches (whoever reads the
    // renderInfos list only uses the chunk; the other fields were only read by the search).

    private static boolean armed;
    private static RenderGlobal bfsRg;
    private static Entity bfsEntity;
    private static ICamera bfsCamera;
    private static double bfsPt;
    private static int bfsFrame;
    private static boolean bfsSpectator;

    /** The search's renderChunksMany as the game's loop sees it (see {@link #many}). */
    private static boolean bfsMany;

    private static List<Object> checkStart;
    private static List<?> previous;

    /** setupTerrain calls: one per rendered frame (the layer copy's rebuilds, ChunkInfoFilter). */
    static int frames;

    private static Object[] qInfo = new Object[0];
    private static RenderChunk[] qChunk = new RenderChunk[0];
    private static byte[] qFacing = new byte[0];
    private static byte[] qMask = new byte[0];
    private static int[] qIndex = new int[0];
    private static final boolean VANILLA_BFS = ChunkGraph.VANILLA || EngineOptions.VANILLA_BFS;
    private static final boolean CHECK_BFS = !VANILLA_BFS && EngineOptions.CHECK_BFS;

    private static int checkCompiled;
    private static final CheckReport REPORT = new CheckReport(5_000_000_000L);
    private static long bfsChunks;
    private static long bfsInconclusive;

    private ChunkSearch() {}

    /** The RenderGlobal whose setupTerrain is running, or null outside it. */
    static RenderGlobal currentRg() {
        return bfsRg;
    }

    /**
     * setupTerrain call in renderWorldPass: stores the arguments for the search and calls the
     * original.
     */
    static void setupTerrain(
            Object rgObj,
            Object entityObj,
            double partialTicks,
            Object cameraObj,
            int frame,
            boolean spectator) {
        RenderGlobal rg = (RenderGlobal) rgObj;
        Entity entity = (Entity) entityObj;
        ICamera camera = (ICamera) cameraObj;
        ChunkInfoFilter.lastRg = rg;
        dev.xavier.stein.gfx.SteinParticleCull.frame(camera);
        // A spectator used to leave the search to the game's loop (a local variable of the search
        // changes when the camera is inside a block); many() now computes that variable, so the
        // bench's spectator passes take this search too instead of allocating per visited chunk.
        armed = !VANILLA_BFS;
        bfsSpectator = spectator;
        bfsRg = rg;
        bfsEntity = entity;
        bfsCamera = camera;
        bfsPt = partialTicks;
        bfsFrame = frame;
        frames++;
        // the list of the last search: the game replaces it before its loop (SearchRate)
        previous = rg.renderInfos;
        if (!armed || CHECK_BFS) {
            SearchRate.forget();
        }
        try {
            rg.setupTerrain(entity, partialTicks, camera, frame, spectator);
        } finally {
            armed = false;
            checkStart = null;
            bfsRg = null;
            bfsEntity = null;
            bfsCamera = null;
            previous = null;
        }
    }

    /**
     * The queue.isEmpty() of the search loop: on the first turn, the whole search; the queue comes
     * back empty.
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    static boolean bfsLoop(Object queue) {
        Queue<Object> q = (Queue<Object>) queue;
        if (!armed) {
            boolean empty = q.isEmpty();
            if (empty && checkStart != null) {
                List<Object> start = checkStart;
                checkStart = null;
                compare(start);
            }
            return empty;
        }
        armed = false;
        bfsMany = many(bfsRg, bfsEntity, bfsPt, bfsSpectator);
        if (CHECK_BFS) {
            ChunkWatch.searches++;
            // The game does the search; at the end it is redone here and the two lists are
            // compared.
            checkStart = new ArrayList<>(q);
            checkCompiled = ChunkGraph.compiledVersion;
            return q.isEmpty();
        }
        List<Object> start = new ArrayList<>(q);
        q.clear();
        if (SearchRate.keep(bfsRg, bfsEntity, bfsCamera, start, previous, bfsMany)) {
            bfsRg.renderInfos = (List) previous;
            return true;
        }
        ChunkWatch.searches++;
        SearchRate.searched(
                bfsRg, bfsEntity, bfsCamera, start, ChunkGraph.compiledVersion, bfsMany);
        List<Object> out = (List<Object>) (List<?>) bfsRg.renderInfos;
        if (out instanceof ArrayList<Object> list && previous != null) {
            // the game's new list grew one copy at a time: 2.2 GB in 50 s at distance 32
            list.ensureCapacity(previous.size() + previous.size() / 8 + 16);
        }
        bfs(start, out, bfsFrame);
        return true;
    }

    private static void bfs(List<Object> start, List<Object> out, int frame) {
        if (ChunkGraph.dx == null) {
            ChunkGraph.offsets();
        }
        if (ChunkSoA.OFF) {
            bfsObjects(start, out, frame);
        } else {
            bfsArrays(start, out, frame);
        }
    }

    @SuppressWarnings("unchecked")
    private static void bfsObjects(List<Object> start, List<Object> out, int frame) {
        RenderGlobal rg = bfsRg;
        Entity e = bfsEntity;
        FrustumBox.begin(bfsCamera);
        double partialTicks = bfsPt;
        // The BlockPos of the player's chunk, as setupTerrain computes it (interpolated position).
        double lx = e.lastTickPosX;
        double lz = e.lastTickPosZ;
        int px = BlockMath.floor((lx + (e.posX - lx) * partialTicks) / 16.0) * 16;
        int pz = BlockMath.floor((lz + (e.posZ - lz) * partialTicks) / 16.0) * 16;
        int limit = rg.renderDistanceChunks * 16;
        ViewFrustum vf = rg.viewFrustum;
        int cy = vf.countChunksY;
        int cx = vf.countChunksX;
        int cz = vf.countChunksZ;
        RenderChunk[] chunks = vf.renderChunks;
        boolean many = bfsMany;
        int cap = chunks.length + start.size() + 1;
        if (qInfo.length < cap) {
            qInfo = new Object[cap];
            qChunk = new RenderChunk[cap];
            qFacing = new byte[cap];
            qMask = new byte[cap];
        }
        int tail = 0;
        for (Object info : start) {
            EnumFacing f = (EnumFacing) ChunkGraph.INFO_FACING.get(info);
            int mask = 0;
            for (Object s : (Set<Object>) ChunkGraph.INFO_SET.get(info)) {
                mask |= 1 << ((Enum<?>) s).ordinal();
            }
            qInfo[tail] = info;
            qChunk[tail] = (RenderChunk) ChunkGraph.INFO_CHUNK.get(info);
            qFacing[tail] = (byte) (f == null ? -1 : f.ordinal());
            qMask[tail] = (byte) mask;
            tail++;
        }
        int head = 0;
        while (head < tail) {
            Object info = qInfo[head];
            RenderChunk rc = qChunk[head];
            int facing = qFacing[head];
            int mask = qMask[head];
            qInfo[head] = null;
            qChunk[head] = null;
            head++;
            out.add(info);
            ChunkCorner.sync(rc);
            int rx = ChunkCorner.x(rc);
            int ry = ChunkCorner.y(rc);
            int rz = ChunkCorner.z(rc);
            long visibility = -1L; // ChunkVisibility bits, read on first use
            for (int f = 0; f < 6; f++) {
                // getRenderChunkOffset: the neighbouring position, the distance and height tests
                // and the ViewFrustum's circular index.
                int ox = rx + ChunkGraph.dx[f] * 16;
                int oy = ry + ChunkGraph.dy[f] * 16;
                int oz = rz + ChunkGraph.dz[f] * 16;
                RenderChunk n = null;
                if (Math.abs(px - ox) <= limit
                        && oy >= 0
                        && oy < 256
                        && Math.abs(pz - oz) <= limit) {
                    int j = BlockMath.bucket(oy);
                    if (j >= 0 && j < cy) {
                        int i = BlockMath.bucket(ox) % cx;
                        if (i < 0) {
                            i += cx;
                        }
                        int k = BlockMath.bucket(oz) % cz;
                        if (k < 0) {
                            k += cz;
                        }
                        n = chunks[(k * cy + j) * cx + i];
                    }
                }
                // The game's tests, in the same order.
                if (many && (mask & (1 << ChunkGraph.opposite[f])) != 0) {
                    continue;
                }
                if (many && facing >= 0) {
                    if (visibility == -1L) {
                        visibility = ChunkVisibility.of(rc);
                    }
                    if (!ChunkVisibility.visible(visibility, ChunkGraph.opposite[facing], f)) {
                        continue;
                    }
                }
                if (n == null || !n.setFrameIndex(frame) || !FrustumBox.inside(n)) {
                    continue;
                }
                Object ni = ChunkGraph.RC_INFO.get(n);
                if (ni == null) {
                    ni = newInfo(rg, n, ChunkGraph.facings[f]);
                    ChunkGraph.RC_INFO.set(n, ni);
                }
                qInfo[tail] = ni;
                qChunk[tail] = n;
                qFacing[tail] = (byte) f;
                qMask[tail] = (byte) (mask | 1 << f);
                tail++;
            }
        }
    }

    /**
     * The same search over {@link ChunkSoA}'s arrays: the same queue order, tests, short-circuits
     * and visited marking, without reading the RenderChunks.
     */
    @SuppressWarnings("unchecked")
    private static void bfsArrays(List<Object> start, List<Object> out, int frame) {
        RenderGlobal rg = bfsRg;
        Entity e = bfsEntity;
        FrustumBox.begin(bfsCamera);
        boolean own = FrustumBox.own();
        double partialTicks = bfsPt;
        double lx = e.lastTickPosX;
        double lz = e.lastTickPosZ;
        int px = BlockMath.floor((lx + (e.posX - lx) * partialTicks) / 16.0) * 16;
        int pz = BlockMath.floor((lz + (e.posZ - lz) * partialTicks) / 16.0) * 16;
        int limit = rg.renderDistanceChunks * 16;
        ViewFrustum vf = rg.viewFrustum;
        ChunkSoA.sync(vf);
        int cy = vf.countChunksY;
        int cx = vf.countChunksX;
        int cz = vf.countChunksZ;
        RenderChunk[] chunks = vf.renderChunks;
        int[] sx = ChunkSoA.x;
        int[] sy = ChunkSoA.y;
        int[] sz = ChunkSoA.z;
        long[] vis = ChunkSoA.vis;
        int[] visited = ChunkSoA.frame;
        int[] six = ChunkSoA.ix;
        int[] siy = ChunkSoA.iy;
        int[] siz = ChunkSoA.iz;
        Object[] infos = ChunkSoA.info;
        boolean many = bfsMany;
        int cap = chunks.length + start.size() + 1;
        if (qInfo.length < cap) {
            qInfo = new Object[cap];
            qChunk = new RenderChunk[cap];
            qFacing = new byte[cap];
            qMask = new byte[cap];
        }
        if (qIndex.length < cap) {
            qIndex = new int[cap];
        }
        int tail = 0;
        for (Object info : start) {
            EnumFacing f = (EnumFacing) ChunkGraph.INFO_FACING.get(info);
            int mask = 0;
            for (Object s : (Set<Object>) ChunkGraph.INFO_SET.get(info)) {
                mask |= 1 << ((Enum<?>) s).ordinal();
            }
            RenderChunk rc = (RenderChunk) ChunkGraph.INFO_CHUNK.get(info);
            int index = ChunkSoA.index(rc);
            // The game marked the starting chunks as visited before its loop.
            visited[index] = frame;
            qInfo[tail] = info;
            qIndex[tail] = index;
            qFacing[tail] = (byte) (f == null ? -1 : f.ordinal());
            qMask[tail] = (byte) mask;
            tail++;
        }
        // Only the starting entries keep their render information in the queue (the game made
        // those); every other one is the slot's, so the queue holds no references (each reference
        // store pays the collector's barrier).
        int starts = tail;
        int head = 0;
        while (head < tail) {
            int at = qIndex[head];
            Object info;
            if (head < starts) {
                info = qInfo[head];
                qInfo[head] = null;
            } else {
                info = infos[at];
            }
            int facing = qFacing[head];
            int mask = qMask[head];
            head++;
            out.add(info);
            int rx = sx[at];
            int ry = sy[at];
            int rz = sz[at];
            long visibility = vis[at];
            int ai = six[at];
            int aj = siy[at];
            int ak = siz[at];
            for (int f = 0; f < 6; f++) {
                int ddx = ChunkGraph.dx[f];
                int ddy = ChunkGraph.dy[f];
                int ddz = ChunkGraph.dz[f];
                int ox = rx + ddx * 16;
                int oy = ry + ddy * 16;
                int oz = rz + ddz * 16;
                int n = -1;
                if (Math.abs(px - ox) <= limit
                        && oy >= 0
                        && oy < 256
                        && Math.abs(pz - oz) <= limit) {
                    // the indices the game computes from (ox, oy, oz): one away from this chunk's
                    int j = aj + ddy;
                    if (j >= 0 && j < cy) {
                        int i = ai + ddx;
                        if (i < 0) {
                            i += cx;
                        } else if (i >= cx) {
                            i -= cx;
                        }
                        int k = ak + ddz;
                        if (k < 0) {
                            k += cz;
                        } else if (k >= cz) {
                            k -= cz;
                        }
                        n = (k * cy + j) * cx + i;
                        if (chunks[n] == null) {
                            n = -1;
                        }
                    }
                }
                // The game's tests, in the same order.
                if (many && (mask & (1 << ChunkGraph.opposite[f])) != 0) {
                    continue;
                }
                if (many
                        && facing >= 0
                        && !ChunkVisibility.visible(visibility, ChunkGraph.opposite[facing], f)) {
                    continue;
                }
                // n.setFrameIndex(frame) marks the chunk even when the frustum then refuses it.
                if (n < 0 || visited[n] == frame) {
                    continue;
                }
                visited[n] = frame;
                if (own
                        ? !FrustumBox.insideAt(sx[n], sy[n], sz[n])
                        : !FrustumBox.inside(chunks[n])) {
                    continue;
                }
                if (infos[n] == null) {
                    RenderChunk rc = chunks[n];
                    Object ni = ChunkGraph.RC_INFO.get(rc);
                    if (ni == null) {
                        ni = newInfo(rg, rc, ChunkGraph.facings[f]);
                        ChunkGraph.RC_INFO.set(rc, ni);
                    }
                    infos[n] = ni;
                }
                qIndex[tail] = n;
                qFacing[tail] = (byte) f;
                qMask[tail] = (byte) (mask | 1 << f);
                tail++;
            }
        }
    }

    /**
     * The search loop's renderChunksMany (flag1 in setupTerrain): the option, turned off when a
     * spectator's camera is inside an opaque block. The game makes that test only when the camera's
     * section exists (inside the view frustum's height), on the camera block it built from the
     * interpolated position plus the eye height; this is the same position, the same lookup and the
     * same test. One BlockPos per search, and only for a spectator.
     */
    private static boolean many(RenderGlobal rg, Entity e, double partialTicks, boolean spectator) {
        boolean many = rg.mc.renderChunksMany;
        if (!many || !spectator) {
            return many;
        }
        double x = e.lastTickPosX + (e.posX - e.lastTickPosX) * partialTicks;
        double y = e.lastTickPosY + (e.posY - e.lastTickPosY) * partialTicks;
        double z = e.lastTickPosZ + (e.posZ - e.lastTickPosZ) * partialTicks;
        BlockPos camera = new BlockPos(x, y + (double) e.getEyeHeight(), z);
        if (rg.viewFrustum.getRenderChunk(camera) == null) {
            return true;
        }
        return !rg.theWorld.getBlockState(camera).getBlock().isOpaqueCube();
    }

    /** A ContainerLocalRenderInformation (a class that cannot be named here), counter 0. */
    private static Object newInfo(RenderGlobal rg, RenderChunk chunk, EnumFacing facing) {
        try {
            return (Object)
                    ChunkGraph.INFO_NEW.invokeExact(
                            (Object) rg, (Object) chunk, (Object) facing, 0);
        } catch (Throwable t) {
            throw new IllegalStateException(t);
        }
    }

    /** Check: the search done here, with another frame index, against the list the game built. */
    @SuppressWarnings("unchecked")
    private static void compare(List<Object> start) {
        if (start.isEmpty()) {
            return;
        }
        int fake = bfsFrame ^ 0x40000000;
        for (Object info : start) {
            boolean ignored = ((RenderChunk) ChunkGraph.INFO_CHUNK.get(info)).setFrameIndex(fake);
        }
        List<Object> ours = new ArrayList<>();
        bfs(start, ours, fake);
        List<Object> vanilla = (List<Object>) (List<?>) bfsRg.renderInfos;
        boolean same = ours.size() == vanilla.size();
        for (int i = 0; same && i < ours.size(); i++) {
            same =
                    ChunkGraph.INFO_CHUNK.get(ours.get(i))
                            == ChunkGraph.INFO_CHUNK.get(vanilla.get(i));
        }
        if (ChunkGraph.compiledVersion != checkCompiled) {
            // A chunk changed compilation between the two searches: the comparison is worthless.
            bfsInconclusive++;
        } else {
            bfsChunks += vanilla.size();
            if (REPORT.compared(same)) {
                Log.info(
                        "bfs",
                        "DIVERGENCE: "
                                + ours.size()
                                + " chunks here x "
                                + vanilla.size()
                                + " in the game");
            }
        }
        if (REPORT.due()) {
            Log.info(
                    "bfs",
                    "check: %d searches, %d chunks, %d divergences, %d inconclusive",
                    REPORT.checks,
                    bfsChunks,
                    REPORT.divergences,
                    bfsInconclusive);
        }
    }
}
