/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.bridge.engine;

import dev.xavier.stein.bridge.bench.BenchCounters;
import dev.xavier.stein.bridge.core.Log;
import dev.xavier.stein.gfx.SteinTerrain;

import net.minecraft.client.renderer.ChunkRenderContainer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.VboRenderList;
import net.minecraft.client.renderer.VertexBufferUploader;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.chunk.ChunkRenderDispatcher;
import net.minecraft.client.renderer.chunk.CompiledChunk;
import net.minecraft.client.renderer.chunk.RenderChunk;
import net.minecraft.client.renderer.vertex.VertexBuffer;
import net.minecraft.client.renderer.vertex.VertexFormat;
import net.minecraft.util.EnumWorldBlockLayer;

import org.lwjgl.system.MemoryUtil;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.nio.ByteBuffer;
import java.util.List;

/**
 * The game's chunk geometry handed to Stein GFX's terrain ({@link SteinTerrain}) instead of one
 * buffer per chunk and layer.
 *
 * <p>In the game (VBO path), each chunk has one buffer per layer: on every build, a glBufferData on
 * the render thread, and, every frame, for each chunk: push, translate, multMatrix, bind, 4
 * pointers, draw, pop — thousands of calls at a high render distance. Here the build's upload goes
 * to {@link SteinTerrain}, which keeps the geometry in its own buffers and draws each layer at
 * once, in the game's chunk order (the translucent layer depends on it). The chunk keeps only its
 * handle there, in fields the patcher adds to VertexBuffer.
 *
 * <p>With this on, the VBO path always applies (the display list one draws the same image); the
 * game's option stays as the player left it. When Stein's terrain is not available, the game's own
 * path.
 */
public final class ChunkArena {

    /**
     * The game's BLOCK format: position (3 float), color (4 byte), texture (2 float), light (2
     * short).
     */
    private static final int VERTEX = 28;

    // Modes of the terrain path (see "state").
    private static final int MODE_VANILLA = 0;
    private static final int MODE_STEIN_GFX = 2;

    // The fields the patcher adds to VertexBuffer do not exist in the readable-name jar: by handle.
    private static final VarHandle SB_REGION; // VertexBuffer.sbRegion
    private static final VarHandle SB_COUNT; // VertexBuffer.sbCount
    private static final VarHandle SB_PREP; // WorldRenderer.sbPrep: its layer already converted

    static {
        try {
            MethodHandles.Lookup l = MethodHandles.lookup();
            SB_REGION = l.findVarHandle(VertexBuffer.class, "sbRegion", Object.class);
            SB_COUNT = l.findVarHandle(VertexBuffer.class, "sbCount", int.class);
            SB_PREP = l.findVarHandle(WorldRenderer.class, "sbPrep", Object.class);
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    /**
     * -1 = not yet decided (needs the graphics device), 0 = game, 2 = the terrain on Stein's
     * graphics API ({@link SteinTerrain}): the same hooks, its geometry and its drawing.
     */
    private static int state = -1;

    private static boolean active() {
        if (state < 0) {
            state = SteinTerrain.enabled() ? MODE_STEIN_GFX : MODE_VANILLA;
            if (state == MODE_VANILLA) {
                Log.info("chunks", "Stein terrain not available: the game's own path");
            }
        }
        return state != MODE_VANILLA;
    }

    private ChunkArena() {}

    /** Releases the chunk buffer's current range (if any). */
    private static void release(Object vb) {
        // (Object) before the cast: VarHandle.get has a polymorphic signature, and the cast type
        // would go into the call descriptor; with Object it names none of our classes.
        Object handle = (Object) SB_REGION.get(vb);
        if (handle != null) {
            SteinTerrain.release(handle);
        }
        SB_REGION.set(vb, (Object) null);
        SB_COUNT.set(vb, 0);
    }

    /**
     * End of frame (Display.update): the terrain's (the slices released go back after their fence).
     */
    public static void endFrame() {
        if (ChunkWatch.ENABLED) {
            ChunkWatch.endFrame(state);
        }
        if (state == MODE_STEIN_GFX) {
            SteinTerrain.endFrame();
        }
    }

    // ---- hooks ----

    /**
     * In place of OpenGlHelper.useVbo(): with Stein's terrain or regions, the VBO path always
     * applies.
     */
    public static boolean useVbo() {
        return active() || OpenGlHelper.useVbo();
    }

    /** The layer of the upload under way ({@link #uploadBuffer}); -1: unknown. */
    private static int uploadLayer = -1;

    /**
     * In place of chunkRenderDispatcher.uploadChunk(layer, worldRenderer, renderChunk, compiled) in
     * ChunkRenderWorker.processTask, on the build thread that finished the layer: converts it for
     * the terrain first ({@link SteinTerrain#prepare}), so the render thread's upload only copies.
     */
    public static Object uploadChunk(
            Object dispatcher, Object layer, Object rendererObj, Object chunk, Object compiled) {
        WorldRenderer renderer = (WorldRenderer) rendererObj;
        // the mode is decided on the render thread: until then, the upload converts
        VertexFormat format = state == MODE_STEIN_GFX ? renderer.getVertexFormat() : null;
        if (format != null && format.getNextOffset() == VERTEX) {
            ByteBuffer data = renderer.getByteBuffer();
            int count = data.remaining() / VERTEX;
            if (count > 0) {
                Object prep = (Object) SB_PREP.get(renderer);
                SB_PREP.set(
                        renderer,
                        SteinTerrain.prepare(
                                prep,
                                MemoryUtil.memAddress(data),
                                count,
                                ((EnumWorldBlockLayer) layer).ordinal()));
            }
        }
        return ((ChunkRenderDispatcher) dispatcher)
                .uploadChunk(
                        (EnumWorldBlockLayer) layer,
                        renderer,
                        (RenderChunk) chunk,
                        (CompiledChunk) compiled);
    }

    /**
     * In place of renderChunk.getVertexBufferByLayer(layer) in ChunkRenderDispatcher.uploadChunk,
     * right before uploadVertexBuffer (game thread): notes the layer for {@link #upload}.
     */
    public static Object uploadBuffer(Object chunk, int layer) {
        uploadLayer = layer;
        return ((RenderChunk) chunk).getVertexBufferByLayer(layer);
    }

    /**
     * In place of VertexBufferUploader.draw(worldRenderer) in uploadVertexBuffer: the geometry goes
     * to Stein's terrain.
     */
    public static void upload(Object uploaderObj, Object rendererObj) {
        BenchCounters.chunkUpload();
        int layer = uploadLayer;
        uploadLayer = -1;
        VertexBufferUploader uploader = (VertexBufferUploader) uploaderObj;
        WorldRenderer renderer = (WorldRenderer) rendererObj;
        if (!active()) {
            uploader.draw(renderer);
            return;
        }
        Object vb = uploader.vertexBuffer;
        ChunkWatch.uploads++;
        renderer.reset(); // like the original, before reading the buffer
        // Renderer that never began (no format): there is no geometry in it. Happens on a world
        // change with a chunk still being built — the server that takes you from the lobby to the
        // world right after /login —, and reading the format size crashed the game ("Rendering
        // chunk", NullPointerException). It is an empty layer: the old range goes away.
        VertexFormat format = renderer.getVertexFormat();
        if (format == null) {
            release(vb);
            return;
        }
        if (format.getNextOffset() != VERTEX) {
            uploader.draw(renderer);
            return;
        }
        ByteBuffer data = renderer.getByteBuffer();
        int count = data.remaining() / VERTEX;
        release(vb);
        if (count == 0) {
            return;
        }
        // The build uses translation = -chunk position.
        int cx = (int) Math.round(-renderer.xOffset);
        int cy = (int) Math.round(-renderer.yOffset);
        int cz = (int) Math.round(-renderer.zOffset);
        SB_REGION.set(
                vb,
                SteinTerrain.upload(
                        MemoryUtil.memAddress(data),
                        count,
                        cx,
                        cy,
                        cz,
                        layer,
                        (Object) SB_PREP.get(renderer)));
        SB_COUNT.set(vb, count);
    }

    /** In place of VertexBuffer.deleteGlBuffers() in RenderChunk.deleteGlResources. */
    public static void delete(Object vb) {
        if (state == MODE_STEIN_GFX) {
            release(vb);
        }
        ((VertexBuffer) vb).deleteGlBuffers();
    }

    /** In place of renderContainer.renderChunkLayer(layer) in RenderGlobal.renderBlockLayer. */
    public static void render(Object containerObj, Object layerObj) {
        ChunkRenderContainer container = (ChunkRenderContainer) containerObj;
        EnumWorldBlockLayer layer = (EnumWorldBlockLayer) layerObj;
        if (!active() || !(container instanceof VboRenderList)) {
            container.renderChunkLayer(layer);
            return;
        }
        if (!container.initialized) {
            return;
        }
        List<RenderChunk> chunks = container.renderChunks;
        double vx = container.viewEntityX;
        double vy = container.viewEntityY;
        double vz = container.viewEntityZ;
        int ordinal = layer.ordinal();
        if (ChunkWatch.ENABLED && ordinal == 0) {
            ChunkWatch.layerListed(chunks.size(), vx, vz);
        }
        // List equal to the saved build one and no range swapped since: each chunk's range is
        // not even read (it was three objects per chunk, each a cache miss: RenderChunk, buffer
        // vector, VertexBuffer).
        if (SteinTerrain.begin(ordinal, chunks)) {
            for (RenderChunk chunk : chunks) {
                Object vb = chunk.getVertexBufferByLayer(ordinal);
                Object handle = (Object) SB_REGION.get(vb);
                SteinTerrain.add(handle); // null: no geometry (empty layer)
            }
        }
        SteinTerrain.draw(vx, vy, vz);
        GlStateManager.resetColor();
        chunks.clear();
    }
}
