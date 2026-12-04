/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.bridge.engine;

import dev.xavier.stein.gfx.SteinLazyGl;
import dev.xavier.stein.gfx.SteinModelInstancer;
import dev.xavier.stein.gfx.gl.SteinCoreGl;

import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;

import org.lwjgl.opengl.GL11;

import java.nio.ByteBuffer;
import java.util.Arrays;

/**
 * The model parts' display lists, between the game and Stein GFX's per-instance draw.
 *
 * <p>Each ModelRenderer compiles its box into a display list and draws it every frame with its
 * matrix. Here:
 *
 * <ul>
 *   <li>when the list is compiled, the vertices going into it are captured from the Tessellator
 *       (the same position and texture floats, the same normal) and handed to {@link
 *       SteinModelInstancer}, which keeps them on the GPU;
 *   <li>when drawing outside Stein GFX's own part path ({@code SteinEntityInstancer}), the part
 *       continues through the recorded display list.
 * </ul>
 *
 * <p>The patcher inserts {@link #flush} (or {@link #restore}) before every OpenGL call site of the
 * game, so Stein GFX's deferred state goes out before any state change, as in the original order.
 */
public final class ModelBatch {

    /** x y z u v nx ny nz, as floats. */
    private static final int FLOATS = 8;

    // ---- captured geometry of the list being compiled ----
    private static int capturing;
    private static float[] captureBuf = new float[24 * FLOATS * 8];
    private static int captureLen;
    private static boolean captureOk;

    private ModelBatch() {}

    // ---- ModelRenderer display list compilation (bct.d) ----

    public static void glNewList(int list, int mode) {
        if (list > 0) {
            capturing = list;
            captureLen = 0;
            captureOk = true;
        }
        SteinCoreGl.glNewList(list, mode);
    }

    public static void glEndList() {
        if (capturing != 0) {
            if (captureOk && captureLen > 0) {
                SteinModelInstancer.register(capturing, Arrays.copyOf(captureBuf, captureLen));
            }
            capturing = 0;
        }
        SteinCoreGl.glEndList();
    }

    /**
     * Before each face's Tessellator.draw (TexturedQuad.draw): copies the vertices going into the
     * list.
     */
    public static void captureQuad() {
        if (capturing == 0 || !captureOk) {
            return;
        }
        WorldRenderer wr = Tessellator.getInstance().getWorldRenderer();
        int count = wr.getVertexCount();
        int bytes = wr.getBufferSize() * 4;
        int mode = wr.getDrawMode();
        // Expected format: POSITION_TEX_NORMAL (3 floats, 2 floats, 3 bytes + 1), quads.
        if (mode != GL11.GL_QUADS || count == 0 || bytes != count * 24) {
            captureOk = false;
            return;
        }
        ByteBuffer b = wr.getByteBuffer();
        if (captureLen + count * FLOATS > captureBuf.length) {
            captureBuf =
                    Arrays.copyOf(
                            captureBuf,
                            Math.max(captureBuf.length * 2, captureLen + count * FLOATS));
        }
        for (int v = 0; v < count; v++) {
            int o = v * 24;
            float[] c = captureBuf;
            int k = captureLen;
            c[k] = b.getFloat(o);
            c[k + 1] = b.getFloat(o + 4);
            c[k + 2] = b.getFloat(o + 8);
            c[k + 3] = b.getFloat(o + 12);
            c[k + 4] = b.getFloat(o + 16);
            // Signed byte normal, normalized as GL does (c / 127).
            c[k + 5] = Math.max(b.get(o + 20) / 127f, -1f);
            c[k + 6] = Math.max(b.get(o + 21) / 127f, -1f);
            c[k + 7] = Math.max(b.get(o + 22) / 127f, -1f);
            captureLen += FLOATS;
        }
    }

    // ---- part draw (bfl.o inside ModelRenderer.render / renderWithRotation) ----

    public static void callList(int list) {
        flush();
        GlStateManager.callList(list);
    }

    /** Sends Stein GFX's deferred state to the driver. Before any OpenGL call from the game. */
    public static void flush() {
        if (SteinLazyGl.dirty()) {
            SteinLazyGl.sync();
        }
    }

    /** Before calls that use arrays or buffers: the same as {@link #flush}. */
    public static void restore() {
        flush();
    }
}
