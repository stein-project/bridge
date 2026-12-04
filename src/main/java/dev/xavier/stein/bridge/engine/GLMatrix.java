/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.bridge.engine;

import dev.xavier.stein.bridge.core.Log;
import dev.xavier.stein.gfx.SteinEntityDeferred;
import dev.xavier.stein.gfx.gl.SteinCoreGl;

import net.minecraft.client.renderer.GlStateManager;

import java.nio.FloatBuffer;
import java.util.Arrays;

/**
 * MODELVIEW and TEXTURE (unit 0) matrix stacks kept in Java: Stein GFX reads the finished matrices
 * from here, and nothing is sent to the driver (the core profile and Vulkan have no matrix stack).
 *
 * <p>With 400 players in view, each part of each model is drawn with push, translate, rotate,
 * callList, pop — per frame, ~25 thousand pushes and well over 100 thousand matrix commands. Here
 * those operations are arithmetic in Java.
 *
 * <p>TEXTURE: the enchantment glint rebuilds the texture matrix on every pass (loadIdentity, scale,
 * rotate, translate). On unit 0 this also stays in Java; other units (lightmap on 1) go to {@link
 * SteinCoreGl}, which tracks what Stein GFX needs. glGetFloat of the two matrices is answered from
 * here. While a display list is being compiled nothing is kept here: whatever is called there goes
 * to the list, as in the original.
 *
 * <p>PROJECTION goes to {@link SteinCoreGl}, which tracks it. The mode switch (glMatrixMode) waits
 * until an operation needs it.
 */
public final class GLMatrix {

    private static final int GL_MODELVIEW = 0x1700;
    private static final int GL_PROJECTION = 0x1701;
    private static final int GL_TEXTURE = 0x1702;
    private static final int GL_MODELVIEW_MATRIX = 0x0BA6;
    private static final int GL_TEXTURE_MATRIX = 0x0BA8;

    /** Destination of a matrix operation. */
    private static final int PASS = 0;

    private static final int MV = 1;
    private static final int TEX = 2;

    // ---- MODELVIEW ----
    private static final float[] M = new float[16];

    private static float[][] stack = new float[64][16];
    private static int depth;

    // ---- TEXTURE of unit 0 ----
    private static final float[] T = new float[16];

    private static float[][] texStack = new float[8][16];

    /**
     * Per level of the TEXTURE stack: the saved matrix was the identity (the texIdentity from when
     * it was pushed).
     */
    private static boolean[] texStackIdentity = new boolean[8];

    private static int texDepth;
    private static boolean texIdentity = true;

    private static final float[] SCRATCH = new float[16];

    /** Mode requested by the game and mode last passed to {@link SteinCoreGl}. */
    private static int mode = GL_MODELVIEW;

    private static int driverMode = GL_MODELVIEW;
    private static boolean compiling;
    private static boolean warnedList;

    static {
        Mat4.identity(M);
        Mat4.identity(T);
    }

    private GLMatrix() {}

    // ---- GlStateManager: diverted from all of the game's call sites ----

    public static void matrixMode(int m) {
        if (compiling) {
            warnList();
            GlStateManager.matrixMode(m);
            return;
        }
        mode = m;
    }

    public static void pushMatrix() {
        int t = target();
        if (t == MV) {
            if (depth == stack.length) {
                stack = grow(stack);
            }
            System.arraycopy(M, 0, stack[depth++], 0, 16);
        } else if (t == TEX) {
            if (texDepth == texStack.length) {
                texStack = grow(texStack);
                texStackIdentity = Arrays.copyOf(texStackIdentity, texStack.length);
            }
            texStackIdentity[texDepth] = texIdentity;
            System.arraycopy(T, 0, texStack[texDepth++], 0, 16);
        } else {
            syncMode();
        }
        if (t == PASS) {
            GlStateManager.pushMatrix();
        }
    }

    public static void popMatrix() {
        int t = target();
        // Empty stack: GL ignores it (GL_STACK_UNDERFLOW); so does this.
        if (t == MV) {
            if (depth > 0) {
                System.arraycopy(stack[--depth], 0, M, 0, 16);
            }
        } else if (t == TEX) {
            if (texDepth > 0) {
                System.arraycopy(texStack[--texDepth], 0, T, 0, 16);
                // The matrix goes back to what it was when pushed: if it was the identity, that is
                // already known (no need to compare again).
                texIdentity = texStackIdentity[texDepth];
            }
        } else {
            syncMode();
        }
        if (t == PASS) {
            GlStateManager.popMatrix();
        }
    }

    public static void loadIdentity() {
        int t = target();
        if (t != PASS) {
            Mat4.identity(shadow(t));
            if (t == TEX) {
                texIdentity = true; // it just became the identity
            }
            return;

        } else {
            syncMode();
        }
        GlStateManager.loadIdentity();
    }

    public static void translate(float x, float y, float z) {
        int t = target();
        if (t != PASS) {
            Mat4.translate(shadow(t), x, y, z);
            touch(t);
            return;

        } else {
            syncMode();
        }
        GlStateManager.translate(x, y, z);
    }

    /** Like the driver, converts to float before the arithmetic. */
    public static void translated(double x, double y, double z) {
        int t = target();
        if (t != PASS) {
            Mat4.translate(shadow(t), (float) x, (float) y, (float) z);
            touch(t);
            return;

        } else {
            syncMode();
        }
        GlStateManager.translate(x, y, z);
    }

    public static void rotate(float angle, float x, float y, float z) {
        int t = target();
        if (t != PASS) {
            Mat4.rotate(shadow(t), angle, x, y, z);
            touch(t);
            return;

        } else {
            syncMode();
        }
        GlStateManager.rotate(angle, x, y, z);
    }

    public static void scale(float x, float y, float z) {
        int t = target();
        if (t != PASS) {
            Mat4.scale(shadow(t), x, y, z);
            touch(t);
            return;

        } else {
            syncMode();
        }
        GlStateManager.scale(x, y, z);
    }

    public static void scaled(double x, double y, double z) {
        int t = target();
        if (t != PASS) {
            Mat4.scale(shadow(t), (float) x, (float) y, (float) z);
            touch(t);
            return;

        } else {
            syncMode();
        }
        GlStateManager.scale(x, y, z);
    }

    /** Reads 16 floats from the buffer's position, like glMultMatrixf. */
    public static void multMatrix(FloatBuffer b) {
        int t = target();
        if (t != PASS) {
            b.get(b.position(), SCRATCH);
            Mat4.mul(shadow(t), SCRATCH);
            touch(t);
            return;

        } else {
            syncMode();
        }
        GlStateManager.multMatrix(b);
    }

    public static void ortho(double l, double r, double b, double t0, double n, double f) {
        int t = target();
        if (t != PASS) {
            Mat4.ortho(
                    shadow(t), (float) l, (float) r, (float) b, (float) t0, (float) n, (float) f);
            touch(t);
            return;

        } else {
            syncMode();
        }
        GlStateManager.ortho(l, r, b, t0, n, f);
    }

    /**
     * The emulated matrices come from here; the rest, from the driver. Writes from the position,
     * like glGetFloatv.
     */
    public static void getFloat(int pname, FloatBuffer out) {
        if (pname == GL_MODELVIEW_MATRIX) {
            out.put(out.position(), M);
            return;
        }
        if (pname == GL_TEXTURE_MATRIX && unit0()) {
            out.put(out.position(), T);
            return;
        }
        GlStateManager.getFloat(pname, out);
    }

    // ---- display list compilation ----

    /** Before glNewList: what is pending goes out first, outside the list. */
    public static void beginList() {
        // The tracked mode goes back to MODELVIEW (chunk lists carry recorded push/mult/pop that
        // apply to the current mode).
        ModelBatch.flush();
        if (driverMode != GL_MODELVIEW) {
            SteinCoreGl.glMatrixMode(GL_MODELVIEW);
            driverMode = GL_MODELVIEW;
        }
        compiling = true;
    }

    /** Before glEndList. */
    public static void endList() {
        compiling = false;
    }

    /**
     * Recording a display list (between glNewList and glEndList): nothing can go to the driver
     * outside it.
     */
    public static boolean compiling() {
        return compiling;
    }

    // ---- for Stein GFX ----

    /** Current MODELVIEW (read-only). */
    public static float[] current() {
        return M;
    }

    /** Texture matrix of unit 0, or null if identity (read-only). */
    public static float[] textureOrNull() {
        return texIdentity ? null : T;
    }

    /**
     * Can the part join the batch? Affine MODELVIEW, and a texture applicable on the CPU: affine in
     * (s, t) with r = 0 and q = 1 — no projective division.
     */
    public static boolean batchable() {
        if (compiling || mode != GL_MODELVIEW && mode != GL_TEXTURE) {
            return false;
        }
        if (M[3] != 0f || M[7] != 0f || M[11] != 0f || M[15] != 1f) {
            return false;
        }
        return texIdentity || (T[3] == 0f && T[7] == 0f && T[15] == 1f);
    }

    // ---- internal ----

    /** Where the operation goes: MODELVIEW stack, unit 0's TEXTURE stack, or the driver. */
    private static int target() {
        if (compiling) {
            warnList();
            return PASS;
        }
        if (mode == GL_MODELVIEW) {
            return MV;
        }
        if (mode == GL_TEXTURE && unit0()) {
            return TEX;
        }
        return PASS;
    }

    private static float[] shadow(int t) {
        return t == MV ? M : T;
    }

    private static void touch(int t) {
        if (t == TEX) {
            texIdentity = isIdentity(T);
        }
    }

    private static final int ONE_BITS = Float.floatToRawIntBits(1f);

    /**
     * The same as {@code Arrays.equals(m, IDENTITY)}, without the general array comparison path
     * (the item glint touches the texture matrix ~8 times per item, and that path was the hottest
     * leaf in the crowd). Bit by bit: the identity only has 0 and 1, which no NaN nor -0 equals, so
     * the result is the same as Arrays.equals. Exits at the first difference (after scale or
     * rotate, right at the first element).
     */
    private static boolean isIdentity(float[] m) {
        for (int i = 0; i < 16; i++) {
            if (Float.floatToRawIntBits(m[i]) != ((i % 5 == 0) ? ONE_BITS : 0)) {
                return false;
            }
        }
        return true;
    }

    private static int activeUnit() {
        return GlStateManager.activeTextureUnit;
    }

    private static boolean unit0() {
        return activeUnit() == 0;
    }

    /** Before an operation that goes to the driver, the driver must be in the game's mode. */
    private static void syncMode() {
        // What is pending goes out before the mode switch.
        ModelBatch.flush();
        if (mode == GL_PROJECTION) {
            // The projection is about to change (or be read): what was recorded so far goes out
            // with the current one (the flush reads the projection from
            // GL; the menu panorama draws in perspective in the middle of the screen's pass).
            SteinEntityDeferred.barrier();
        }
        if (!compiling && driverMode != mode) {
            SteinCoreGl.glMatrixMode(mode);
            driverMode = mode;
        }
    }

    private static float[][] grow(float[][] s) {
        float[][] bigger = Arrays.copyOf(s, s.length * 2);
        for (int i = s.length; i < bigger.length; i++) {
            bigger[i] = new float[16];
        }
        return bigger;
    }

    /**
     * A matrix operation during display list compilation goes to the list, not to the Java stack.
     * In 1.8.9 this happens in the chunk upload (ChunkRenderDispatcher: push, multMatrix, draw,
     * pop): the driver applies the segment when the list is called, on top of the matrix loaded at
     * flush, and the pop gives it back — which is why flush guarantees the driver is in MODELVIEW.
     * Reports the first origin, so that another, unbalanced one is noticed.
     */
    private static void warnList() {
        if (!warnedList) {
            warnedList = true;
            Log.trace(
                    "matrix",
                    "matrix operation recorded in a display list (goes to the driver);"
                            + " first origin:");
        }
    }
}
