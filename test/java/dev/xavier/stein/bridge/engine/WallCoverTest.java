/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.bridge.engine;

import java.util.Random;

/** {@link WallCover}: "covered" must never be said of a box that any line from the eye reaches. */
public final class WallCoverTest {

    private WallCoverTest() {}

    public static void main(String[] args) {
        neverHidesWhatALineReaches();
        aHoleInTheWallShows();
        System.out.println("ALL TESTS PASSED");
    }

    private static void assertTrue(boolean ok, String what) {
        if (!ok) {
            throw new AssertionError(what);
        }
    }

    private static final int SIDE = 24;

    /** A box behind walls with holes, slabs of floor and loose blocks, at random. */
    private static boolean[] world(Random r) {
        boolean[] w = new boolean[SIDE * SIDE * SIDE];
        double loose = r.nextInt(3) * 0.1;
        for (int i = 0; i < w.length; i++) {
            w[i] = r.nextDouble() < loose;
        }
        for (int n = 1 + r.nextInt(4); n > 0; n--) {
            int axis = r.nextInt(3);
            int at = r.nextInt(SIDE);
            double holes = r.nextInt(3) * 0.02;
            for (int a = 0; a < SIDE; a++) {
                for (int b = 0; b < SIDE; b++) {
                    int i =
                            axis == 0
                                    ? index(at, a, b)
                                    : axis == 1 ? index(a, at, b) : index(a, b, at);
                    w[i] = r.nextDouble() >= holes;
                }
            }
        }
        return w;
    }

    private static int index(int x, int y, int z) {
        return (x * SIDE + y) * SIDE + z;
    }

    private static boolean solid(boolean[] w, int x, int y, int z) {
        return x >= 0 && y >= 0 && z >= 0 && x < SIDE && y < SIDE && z < SIDE && w[index(x, y, z)];
    }

    /** Walks the segment block by block; true if it gets to the end without a solid block. */
    private static boolean reaches(boolean[] w, double[] a, double[] b) {
        int[] c = new int[3];
        int[] step = new int[3];
        double[] next = new double[3];
        double[] each = new double[3];
        for (int i = 0; i < 3; i++) {
            double d = b[i] - a[i];
            c[i] = (int) Math.floor(a[i]);
            step[i] = d > 0 ? 1 : -1;
            each[i] = d == 0 ? Double.MAX_VALUE : Math.abs(1 / d);
            next[i] = d == 0 ? Double.MAX_VALUE : ((d > 0 ? c[i] + 1 : c[i]) - a[i]) / d;
        }
        while (true) {
            int i = next[0] < next[1] ? (next[0] < next[2] ? 0 : 2) : next[1] < next[2] ? 1 : 2;
            if (next[i] >= 1.0) {
                return true;
            }
            c[i] += step[i];
            next[i] += each[i];
            if (solid(w, c[0], c[1], c[2])) {
                return false;
            }
        }
    }

    private static void neverHidesWhatALineReaches() {
        Random r = new Random(1889);
        int covered = 0;
        for (int n = 0; n < 60_000; n++) {
            boolean[] w = world(r);
            WallCover cover = new WallCover((x, y, z) -> solid(w, x, y, z));
            double[] eye = {r.nextDouble() * SIDE, r.nextDouble() * SIDE, r.nextDouble() * SIDE};
            double[] lo = new double[3];
            double[] hi = new double[3];
            for (int i = 0; i < 3; i++) {
                lo[i] = r.nextDouble() * SIDE;
                hi[i] = lo[i] + 0.5 + r.nextDouble() * 3;
            }
            cover.eye(eye[0], eye[1], eye[2]);
            cover.box(lo[0], lo[1], lo[2], hi[0], hi[1], hi[2]);
            boolean hidden = false;
            for (int axis = 0; axis < 3 && !hidden; axis++) {
                int layer = cover.find(axis);
                hidden = layer != WallCover.NONE;
                assertTrue(!hidden || cover.covers(axis, layer), "find and covers disagree");
            }
            if (!hidden) {
                continue;
            }
            covered++;
            for (int ray = 0; ray < 200; ray++) {
                double[] to = new double[3];
                for (int i = 0; i < 3; i++) {
                    // half of them on the edges and corners, where a mistake would show first
                    double t = r.nextBoolean() ? r.nextInt(2) : r.nextDouble();
                    to[i] = lo[i] + (hi[i] - lo[i]) * t;
                }
                assertTrue(!reaches(w, eye, to), "seen through the wall");
            }
        }
        System.out.println(covered + " covered boxes, 200 lines each");
        assertTrue(covered > 5_000, "too few covered boxes to mean anything: " + covered);
    }

    private static void aHoleInTheWallShows() {
        boolean[] wall = new boolean[SIDE * SIDE * SIDE];
        for (int y = 0; y < SIDE; y++) {
            for (int z = 0; z < SIDE; z++) {
                wall[index(10, y, z)] = true;
            }
        }
        WallCover cover = new WallCover((x, y, z) -> solid(wall, x, y, z));
        cover.eye(5.5, 12.5, 12.5);
        cover.box(14, 12, 12, 15, 14, 13);
        assertTrue(cover.find(0) == 10, "a whole wall hides");
        wall[index(10, 12, 12)] = false;
        assertTrue(cover.find(0) == WallCover.NONE, "a hole shows");
        assertTrue(!cover.covers(0, 10), "the kept layer is checked again");
    }
}
