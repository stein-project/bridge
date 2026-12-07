/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.bridge.engine;

import net.minecraft.util.BlockPos;
import net.minecraft.world.EnumSkyBlock;
import net.minecraft.world.World;

/**
 * The check of {@link ClientLight} ({@code -Dsteinbridge.opt.checkClientLight=true}): the fast
 * relight runs, the light it changed goes back to what it was, the game's relight runs from the
 * same state, and every light value of the cube the walks can reach (18 blocks around) is compared,
 * with the return values. The game's result stays.
 */
final class ClientLightCheck {

    private static final int R = 18;

    private ClientLightCheck() {}

    static boolean compare(World w, EnumSkyBlock type, BlockPos pos) {
        int x0 = pos.getX();
        int z0 = pos.getZ();
        int yMin = Math.max(0, pos.getY() - R);
        int yMax = Math.min(255, pos.getY() + R);
        int[] before = snapshot(w, type, x0, z0, yMin, yMax);
        int sectionsBefore = sections(w, x0, z0);
        boolean ours = ClientLight.relight(w, type, pos);
        int[] mine = snapshot(w, type, x0, z0, yMin, yMax);
        if (sections(w, x0, z0) != sectionsBefore) {
            // a light write made a chunk section, which regenerates the chunk's whole skylight:
            // that cannot be put back, so this one is not compared (the game's code then runs
            // on a world it would also have changed the same way, ours having written first)
            ClientLight.inconclusive();
            return ours;
        }
        restore(w, type, x0, z0, yMin, yMax, before, mine);
        boolean game = w.checkLightFor(type, pos);
        int[] theirs = snapshot(w, type, x0, z0, yMin, yMax);
        int diff = 0;
        for (int i = 0; i < mine.length; i++) {
            if (mine[i] != theirs[i]) {
                diff++;
            }
        }
        ClientLight.report(
                diff == 0 && ours == game,
                type
                        + " at "
                        + pos
                        + ": "
                        + diff
                        + " values differ, returned "
                        + ours
                        + " x "
                        + game);
        return game;
    }

    /** How many chunk sections exist in the chunks two around the change. */
    private static int sections(World w, int x0, int z0) {
        int n = 0;
        for (int cz = (z0 >> 4) - 2; cz <= (z0 >> 4) + 2; cz++) {
            for (int cx = (x0 >> 4) - 2; cx <= (x0 >> 4) + 2; cx++) {
                for (Object s : w.getChunkFromChunkCoords(cx, cz).getBlockStorageArray()) {
                    if (s != null) {
                        n++;
                    }
                }
            }
        }
        return n;
    }

    private static int[] snapshot(World w, EnumSkyBlock type, int x0, int z0, int yMin, int yMax) {
        int side = 2 * R + 1;
        int[] out = new int[side * side * (yMax - yMin + 1)];
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        int k = 0;
        for (int y = yMin; y <= yMax; y++) {
            for (int z = z0 - R; z <= z0 + R; z++) {
                for (int x = x0 - R; x <= x0 + R; x++) {
                    out[k++] = w.getLightFor(type, p.set(x, y, z));
                }
            }
        }
        return out;
    }

    /** Puts back the values the fast relight changed (only those: no new chunk section made). */
    private static void restore(
            World w, EnumSkyBlock type, int x0, int z0, int yMin, int yMax, int[] was, int[] now) {
        int k = 0;
        for (int y = yMin; y <= yMax; y++) {
            for (int z = z0 - R; z <= z0 + R; z++) {
                for (int x = x0 - R; x <= x0 + R; x++, k++) {
                    if (was[k] != now[k]) {
                        BlockPos p = new BlockPos(x, y, z);
                        w.getChunkFromBlockCoords(p).setLightFor(type, p, was[k]);
                    }
                }
            }
        }
    }
}
