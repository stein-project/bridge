/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.bridge.engine;

/**
 * Whether one flat layer of solid blocks covers a box seen from a point: the geometry of {@link
 * EntityOcclusion}, with no game class in it.
 *
 * <p>Everything seen of the box is seen along a segment from the eye to a point of the box. Take a
 * plane between two layers of blocks, with the eye on one side and the whole box on the other:
 * every one of those segments crosses it, and the crossing points lie inside a rectangle that is
 * easy to bound. If each block the segments enter there is a solid cube, every segment ends in one
 * of them and nothing of the box can be seen. The answer "covered" is therefore never wrong; a box
 * hidden by blocks of different layers together (a slope, a corner) is simply not found.
 */
final class WallCover {

    /** The blocks of the world, asked for solid cubes only. */
    interface Blocks {
        boolean solid(int x, int y, int z);
    }

    /** Layers closer to the eye than this do not count: the near plane could cut into them. */
    private static final double NEAR = 0.3;

    /** Blocks looked at in one layer at most: beyond it the layer counts as open. */
    private static final int MAX_CELLS = 64;

    /** No layer: the answer of {@link #find} for a box that may be seen. */
    static final int NONE = Integer.MIN_VALUE;

    /** Slack around the crossing rectangle, for rounding on a block's edge. */
    private static final double EDGE = 1.0e-4;

    private final Blocks blocks;

    /** The eye, then the box: x, y, z each. */
    private final double[] eye = new double[3];

    private final double[] lo = new double[3];
    private final double[] hi = new double[3];

    WallCover(Blocks blocks) {
        this.blocks = blocks;
    }

    void eye(double x, double y, double z) {
        eye[0] = x;
        eye[1] = y;
        eye[2] = z;
    }

    void box(double x0, double y0, double z0, double x1, double y1, double z1) {
        lo[0] = x0;
        lo[1] = y0;
        lo[2] = z0;
        hi[0] = x1;
        hi[1] = y1;
        hi[2] = z1;
    }

    /**
     * The first covering layer from the eye outwards on {@code axis} (0 x, 1 y, 2 z), or {@link
     * #NONE}: the block coordinate of the layer on that axis.
     */
    int find(int axis) {
        double e = eye[axis];
        if (lo[axis] > e) {
            int last = (int) Math.floor(lo[axis]);
            for (int k = (int) Math.ceil(e + NEAR); k <= last; k++) {
                if (covers(axis, k)) {
                    return k;
                }
            }
        } else if (hi[axis] < e) {
            int last = (int) Math.ceil(hi[axis]) - 1;
            for (int k = (int) Math.floor(e - NEAR) - 1; k >= last; k--) {
                if (covers(axis, k)) {
                    return k;
                }
            }
        }
        return NONE;
    }

    /** Whether layer {@code k} (a block coordinate) of {@code axis} covers the box. */
    boolean covers(int axis, int k) {
        double e = eye[axis];
        double plane; // the layer's face on the eye's side
        double near; // the box's nearest and farthest distance along the axis
        double far;
        if (lo[axis] > e) {
            plane = k;
            if (plane < e + NEAR || plane > lo[axis]) {
                return false;
            }
            near = lo[axis] - e;
            far = hi[axis] - e;
        } else if (hi[axis] < e) {
            plane = k + 1.0;
            if (plane > e - NEAR || plane < hi[axis]) {
                return false;
            }
            near = hi[axis] - e;
            far = lo[axis] - e;
        } else {
            return false;
        }
        // how far along its segment each crossing is: between these two
        double most = (plane - e) / near;
        double least = (plane - e) / far;
        int b = axis == 0 ? 1 : 0;
        int c = axis == 2 ? 1 : 2;
        int b0 = low(b, least, most);
        int b1 = high(b, least, most);
        int c0 = low(c, least, most);
        int c1 = high(c, least, most);
        if ((long) (b1 - b0 + 1) * (c1 - c0 + 1) > MAX_CELLS) {
            return false;
        }
        for (int i = b0; i <= b1; i++) {
            for (int j = c0; j <= c1; j++) {
                boolean solid =
                        axis == 0
                                ? blocks.solid(k, i, j)
                                : axis == 1 ? blocks.solid(i, k, j) : blocks.solid(i, j, k);
                if (!solid) {
                    return false;
                }
            }
        }
        return true;
    }

    private int low(int axis, double least, double most) {
        double d = lo[axis] - eye[axis];
        return (int) Math.floor(eye[axis] + d * (d < 0.0 ? most : least) - EDGE);
    }

    private int high(int axis, double least, double most) {
        double d = hi[axis] - eye[axis];
        return (int) Math.floor(eye[axis] + d * (d > 0.0 ? most : least) + EDGE);
    }
}
