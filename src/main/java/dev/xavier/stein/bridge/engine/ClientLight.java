/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.bridge.engine;

import dev.xavier.stein.bridge.core.Log;

import net.minecraft.block.Block;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.init.Blocks;
import net.minecraft.util.BlockPos;
import net.minecraft.world.EnumSkyBlock;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.IChunkProvider;

/**
 * World.checkLightFor for the client's world: the same light propagation, reading through a cache
 * of the chunks around the change instead of the world's lookups.
 *
 * <p>Every block the server changes (a placed or broken block, a piston, an explosion, each block
 * of a multi-block packet) relights on the client's game thread: two breadth-first walks of up to
 * 17 blocks around it, each step reading light and blocks through the world (a new BlockPos, the
 * position checks and a hash lookup of the chunk) many times. A packet of a few hundred blocks took
 * 60 to 80 ms in one frame on the bench. The walks here are the game's, step for step: the same
 * queue encoding and length, the same tests in the same order, the same faces in the same order,
 * the same writes with the same notification to the renderer. Only the reads are cheaper: the
 * chunks within two of the change (all a walk reaches) are looked up once, and positions are
 * reused. The light is only drawn by the client, so the integrated server's world keeps the game's
 * code. {@code -Dsteinbridge.opt.vanillaClientLight=true} relights with the game's code; {@code
 * -Dsteinbridge.opt.checkClientLight=true} runs both from the same state and compares every light
 * value they leave around the change (the game's result is the one kept).
 */
public final class ClientLight {

    private static final boolean VANILLA = EngineOptions.VANILLA_CLIENT_LIGHT;
    private static final boolean CHECK = !VANILLA && EngineOptions.CHECK_CLIENT_LIGHT;

    /** The game's queue length (World.lightUpdateBlockList). */
    private static final int QUEUE = 32768;

    private static final int[] queue = new int[QUEUE];

    // EnumFacing.values() order: DOWN, UP, NORTH, SOUTH, WEST, EAST
    private static final int[] FX = {0, 0, 0, 0, -1, 1};
    private static final int[] FY = {-1, 1, 0, 0, 0, 0};
    private static final int[] FZ = {0, 0, -1, 1, 0, 0};

    // The relight in progress (game thread): its world, origin chunk and the 5x5 chunks around.
    private static World world;
    private static IChunkProvider provider;
    private static int originCx;
    private static int originCz;
    private static final Chunk[] chunks = new Chunk[25];
    private static final byte[] loaded = new byte[25]; // 0 unknown, 1 loaded, 2 not
    private static final BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();

    private static final CheckReport REPORT = new CheckReport(5_000_000_000L);

    private ClientLight() {}

    /**
     * In place of world.checkLightFor(type, pos) in World.checkLight, World.markBlocksDirtyVertical
     * and Chunk.updateSkylightNeighborHeight.
     */
    public static boolean check(Object worldObj, Object typeObj, Object posObj) {
        World w = (World) worldObj;
        EnumSkyBlock type = (EnumSkyBlock) typeObj;
        BlockPos pos = (BlockPos) posObj;
        if (VANILLA || !(w instanceof WorldClient) || world != null) {
            return w.checkLightFor(type, pos); // also a relight inside a relight (never seen)
        }
        if (CHECK) {
            return ClientLightCheck.compare(w, type, pos);
        }
        return relight(w, type, pos);
    }

    /** The fast relight (the check runs it too). */
    static boolean relight(World w, EnumSkyBlock type, BlockPos pos) {
        if (!w.isAreaLoaded(pos, 17, false)) {
            return false;
        }
        begin(w, pos);
        try {
            return walk(w, type, pos.getX(), pos.getY(), pos.getZ());
        } finally {
            end();
        }
    }

    private static void begin(World w, BlockPos pos) {
        world = w;
        provider = w.getChunkProvider();
        originCx = pos.getX() >> 4;
        originCz = pos.getZ() >> 4;
        java.util.Arrays.fill(loaded, (byte) 0);
    }

    private static void end() {
        java.util.Arrays.fill(chunks, null);
        world = null;
        provider = null;
    }

    private static boolean walk(World w, EnumSkyBlock type, int x0, int y0, int z0) {
        int[] q = queue;
        int i = 0;
        int j = 0;
        w.theProfiler.startSection("getBrightness");
        int k = light(type, x0, y0, z0);
        int l = raw(type, x0, y0, z0);
        if (l > k) {
            q[j++] = 133152;
        } else if (l < k) {
            q[j++] = 133152 | k << 18;
            while (i < j) {
                int e = q[i++];
                int x = (e & 63) - 32 + x0;
                int y = (e >> 6 & 63) - 32 + y0;
                int z = (e >> 12 & 63) - 32 + z0;
                int level = e >> 18 & 15;
                if (light(type, x, y, z) != level) {
                    continue;
                }
                setLight(type, x, y, z, 0);
                if (level <= 0) {
                    continue;
                }
                if (Math.abs(x - x0) + Math.abs(y - y0) + Math.abs(z - z0) >= 17) {
                    continue;
                }
                for (int f = 0; f < 6; f++) {
                    int nx = x + FX[f];
                    int ny = y + FY[f];
                    int nz = z + FZ[f];
                    int opacity = Math.max(1, block(nx, ny, nz).getLightOpacity());
                    if (light(type, nx, ny, nz) == level - opacity && j < q.length) {
                        q[j++] =
                                nx - x0 + 32
                                        | ny - y0 + 32 << 6
                                        | nz - z0 + 32 << 12
                                        | level - opacity << 18;
                    }
                }
            }
            i = 0;
        }
        w.theProfiler.endSection();
        w.theProfiler.startSection("checkedPosition < toCheckCount");
        while (i < j) {
            int e = q[i++];
            int x = (e & 63) - 32 + x0;
            int y = (e >> 6 & 63) - 32 + y0;
            int z = (e >> 12 & 63) - 32 + z0;
            int now = light(type, x, y, z);
            int want = raw(type, x, y, z);
            if (want == now) {
                continue;
            }
            setLight(type, x, y, z, want);
            if (want <= now) {
                continue;
            }
            boolean room = j < q.length - 6;
            if (Math.abs(x0 - x) + Math.abs(y0 - y) + Math.abs(z0 - z) >= 17 || !room) {
                continue;
            }
            // west, east, down, up, north, south, as the game asks them
            if (light(type, x - 1, y, z) < want) {
                q[j++] = x - 1 - x0 + 32 + (y - y0 + 32 << 6) + (z - z0 + 32 << 12);
            }
            if (light(type, x + 1, y, z) < want) {
                q[j++] = x + 1 - x0 + 32 + (y - y0 + 32 << 6) + (z - z0 + 32 << 12);
            }
            if (light(type, x, y - 1, z) < want) {
                q[j++] = x - x0 + 32 + (y - 1 - y0 + 32 << 6) + (z - z0 + 32 << 12);
            }
            if (light(type, x, y + 1, z) < want) {
                q[j++] = x - x0 + 32 + (y + 1 - y0 + 32 << 6) + (z - z0 + 32 << 12);
            }
            if (light(type, x, y, z - 1) < want) {
                q[j++] = x - x0 + 32 + (y - y0 + 32 << 6) + (z - 1 - z0 + 32 << 12);
            }
            if (light(type, x, y, z + 1) < want) {
                q[j++] = x - x0 + 32 + (y - y0 + 32 << 6) + (z + 1 - z0 + 32 << 12);
            }
        }
        w.theProfiler.endSection();
        return true;
    }

    // ---- the world's reads and writes, through the chunk cache ----

    /** World.isValid. */
    private static boolean valid(int x, int y, int z) {
        return x >= -30000000
                && z >= -30000000
                && x < 30000000
                && z < 30000000
                && y >= 0
                && y < 256;
    }

    /**
     * The chunk at chunk coordinates (getChunkFromChunkCoords), cached within two of the origin.
     */
    private static Chunk chunk(int cx, int cz) {
        int dx = cx - originCx + 2;
        int dz = cz - originCz + 2;
        if (dx < 0 || dx > 4 || dz < 0 || dz > 4) {
            return world.getChunkFromChunkCoords(cx, cz);
        }
        int s = dz * 5 + dx;
        Chunk c = chunks[s];
        if (c == null) {
            c = world.getChunkFromChunkCoords(cx, cz);
            chunks[s] = c;
        }
        return c;
    }

    /** World.isBlockLoaded(pos): the provider has the chunk (cached likewise). */
    private static boolean loaded(int cx, int cz) {
        int dx = cx - originCx + 2;
        int dz = cz - originCz + 2;
        if (dx < 0 || dx > 4 || dz < 0 || dz > 4) {
            return provider.chunkExists(cx, cz);
        }
        int s = dz * 5 + dx;
        byte b = loaded[s];
        if (b == 0) {
            b = provider.chunkExists(cx, cz) ? (byte) 1 : (byte) 2;
            loaded[s] = b;
        }
        return b == 1;
    }

    /** World.getLightFor. */
    private static int light(EnumSkyBlock type, int x, int y, int z) {
        if (y < 0) {
            y = 0;
        }
        if (!valid(x, y, z) || !loaded(x >> 4, z >> 4)) {
            return type.defaultLightValue;
        }
        return chunk(x >> 4, z >> 4).getLightFor(type, at.set(x, y, z));
    }

    /** World.setLightFor, with its notification to the renderer. */
    private static void setLight(EnumSkyBlock type, int x, int y, int z, int value) {
        if (!valid(x, y, z) || !loaded(x >> 4, z >> 4)) {
            return;
        }
        chunk(x >> 4, z >> 4).setLightFor(type, at.set(x, y, z), value);
        world.notifyLightSet(new BlockPos(x, y, z));
    }

    /** World.getBlockState(pos).getBlock(). */
    private static Block block(int x, int y, int z) {
        if (!valid(x, y, z)) {
            return Blocks.air;
        }
        return chunk(x >> 4, z >> 4).getBlockState(at.set(x, y, z)).getBlock();
    }

    /** World.getRawLight. */
    private static int raw(EnumSkyBlock type, int x, int y, int z) {
        if (type == EnumSkyBlock.SKY && chunk(x >> 4, z >> 4).canSeeSky(at.set(x, y, z))) {
            return 15;
        }
        Block b = block(x, y, z);
        int i = type == EnumSkyBlock.SKY ? 0 : b.getLightValue();
        int j = b.getLightOpacity();
        if (j >= 15 && b.getLightValue() > 0) {
            j = 1;
        }
        if (j < 1) {
            j = 1;
        }
        if (j >= 15) {
            return 0;
        }
        if (i >= 14) {
            return i;
        }
        for (int f = 0; f < 6; f++) {
            int v = light(type, x + FX[f], y + FY[f], z + FZ[f]) - j;
            if (v > i) {
                i = v;
            }
            if (i >= 14) {
                return i;
            }
        }
        return i;
    }

    private static long inconclusive;

    /** A check that could not compare (see {@link ClientLightCheck}). */
    static void inconclusive() {
        inconclusive++;
    }

    static void report(boolean same, String what) {
        if (REPORT.compared(same)) {
            Log.info("light", "client relight DIVERGENCE: " + what);
        }
        if (REPORT.due()) {
            Log.info(
                    "light",
                    "client relight check: %d relights, %d divergences, %d inconclusive",
                    REPORT.checks,
                    REPORT.divergences,
                    inconclusive);
        }
    }
}
