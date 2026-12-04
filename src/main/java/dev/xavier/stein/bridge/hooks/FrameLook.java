/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.bridge.hooks;

import dev.xavier.stein.bridge.engine.Visuals;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.EntityRenderer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.entity.Entity;
import net.minecraft.util.Vec3;
import net.minecraft.world.World;

/**
 * The values of the frame a listener may change, each asked once per frame: the terrain fog (start,
 * end, color), the sky color and the block highlight (shown, color, line width).
 *
 * <p>Each part is asked separately, the first time the game needs it in the frame, with the game's
 * values already in ({@link #part} says which): the sky color is needed before the fog color
 * exists, so they cannot be asked together. The listener changes the fields of that part.
 *
 * <p>Nobody listening ({@link #setActive} false, the default): the hooks read one static field and
 * call the game. Game thread only.
 */
public final class FrameLook {

    public static final int FOG = 0;
    public static final int SKY = 1;
    public static final int HIGHLIGHT = 2;

    private static final int PARTS = 3;

    /** Which part is being asked ({@link #FOG}, {@link #SKY} or {@link #HIGHLIGHT}); read only. */
    public int part;

    /** The terrain fog's start and end, in blocks, and its color (RGB). */
    public float fogStart;

    public float fogEnd;
    public int fogColor;

    /** The sky's color, RGB. */
    public int skyColor;

    /** The outline of the block under the crosshair: shown, color ARGB, line width in pixels. */
    public boolean highlightShown;

    public int highlightColor;
    public float highlightWidth;

    /** The game's highlight: black at 40%, 2 pixels wide. */
    public static final int GAME_HIGHLIGHT_COLOR = 0x66000000;

    public static final float GAME_HIGHLIGHT_WIDTH = 2.0F;

    private static final FrameLook LOOK = new FrameLook();
    private static final int[] ASKED = new int[PARTS];
    private static boolean active;
    private static int frame;

    /** The sky color as the game's Vec3, kept while the color stays the same. */
    private static Vec3 sky;

    private static int skyRgb = -1;

    // The game's values of this frame, to tell whether the listener changed anything.
    private static float gameFogStart;
    private static float gameFogEnd;
    private static int gameSky;

    private FrameLook() {}

    /** Whether any listener changes these values (set by the Loader). */
    public static void setActive(boolean on) {
        active = on;
        frame++;
    }

    static void frameEnd() {
        frame++;
    }

    /** Asks the listener for {@code part}, once per frame; false = nobody listening. */
    private static boolean ask(int part) {
        if (!active || GameHooks.SINK == null) {
            return false;
        }
        if (ASKED[part] == frame) {
            return true;
        }
        ASKED[part] = frame;
        LOOK.part = part;
        try {
            GameHooks.SINK.frameLook(LOOK);
        } catch (Throwable e) {
            GameHooks.fail("frameLook", e);
        }
        return true;
    }

    // ---- the sky ----

    /** In place of World.getSkyColor in renderSky and updateFogColor. */
    static Object skyColor(Object world, Object entity, float partialTicks) {
        Vec3 game = ((World) world).getSkyColor((Entity) entity, partialTicks);
        if (!active) {
            return game;
        }
        int rgb = rgb(game.xCoord, game.yCoord, game.zCoord);
        if (ASKED[SKY] != frame) {
            LOOK.skyColor = rgb;
            gameSky = rgb;
        }
        if (!ask(SKY) || LOOK.skyColor == gameSky) {
            return game;
        }
        if (sky == null || skyRgb != LOOK.skyColor) {
            int c = LOOK.skyColor;
            sky = new Vec3((c >> 16 & 255) / 255.0, (c >> 8 & 255) / 255.0, (c & 255) / 255.0);
            skyRgb = c;
        }
        return sky;
    }

    // ---- the fog ----

    /**
     * After updateFogColor in renderWorldPass: the fog color and the terrain fog's distances are
     * asked here, and the color is applied (the fields setupFog reads, and the clear color
     * updateFogColor has just set).
     */
    static void afterFogColor() {
        if (!active) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        EntityRenderer er = mc.entityRenderer;
        int game = rgb(er.fogColorRed, er.fogColorGreen, er.fogColorBlue);
        if (ASKED[FOG] != frame) {
            float end = mc.gameSettings.renderDistanceChunks * 16;
            gameFogEnd = end;
            gameFogStart = end * 0.75F;
            LOOK.fogStart = gameFogStart;
            LOOK.fogEnd = gameFogEnd;
            LOOK.fogColor = game;
        }
        if (!ask(FOG) || LOOK.fogColor == game) {
            return;
        }
        int c = LOOK.fogColor;
        er.fogColorRed = (c >> 16 & 255) / 255.0F;
        er.fogColorGreen = (c >> 8 & 255) / 255.0F;
        er.fogColorBlue = (c & 255) / 255.0F;
        GlStateManager.clearColor(er.fogColorRed, er.fogColorGreen, er.fogColorBlue, 0.0F);
    }

    /**
     * The terrain fog's start and end for this frame, if a listener changed them: called by {@link
     * Visuals#fogDone} for the terrain fog only. Returns false to keep the game's (or the visual
     * option's).
     */
    public static boolean terrainFog(float[] out) {
        if (!active || ASKED[FOG] != frame) {
            return false;
        }
        if (LOOK.fogStart == gameFogStart && LOOK.fogEnd == gameFogEnd) {
            return false;
        }
        out[0] = LOOK.fogStart;
        out[1] = Math.max(LOOK.fogStart + 0.01F, LOOK.fogEnd);
        return true;
    }

    // ---- the block highlight ----

    /** Asks the highlight; false = the game's own drawing, unchanged. */
    static boolean highlight() {
        if (!active) {
            return false;
        }
        if (ASKED[HIGHLIGHT] != frame) {
            LOOK.highlightShown = true;
            LOOK.highlightColor = GAME_HIGHLIGHT_COLOR;
            LOOK.highlightWidth = GAME_HIGHLIGHT_WIDTH;
        }
        return ask(HIGHLIGHT);
    }

    static boolean highlightShown() {
        return LOOK.highlightShown;
    }

    static int highlightColor() {
        return LOOK.highlightColor;
    }

    static float highlightWidth() {
        return LOOK.highlightWidth;
    }

    private static int rgb(double r, double g, double b) {
        return channel(r) << 16 | channel(g) << 8 | channel(b);
    }

    private static int channel(double v) {
        return (int) Math.round(Math.max(0.0, Math.min(1.0, v)) * 255.0);
    }
}
