/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.bridge.hooks;

import dev.xavier.stein.bridge.showcase.Showcase;

/**
 * The points of EntityRenderer.renderWorldPass where a listener can draw into the world, with the
 * camera matrix: after the sky, after the opaque terrain, after the entities, after the translucent
 * terrain (where the older renderWorld event has always been), last (after the high clouds, before
 * the hand's depth clear) and after the hand (with the hand's projection).
 *
 * <p>Only the layers the listener asked for ({@link #setWanted}) call it: a layer nobody draws in
 * costs one bit test and opens no recording.
 *
 * <p>The hooks are inserted after the Stein GFX ones on the same calls (patcher rule order), so the
 * game's own recording of the sky, the entities and the hand is closed when the listener runs.
 */
public final class WorldLayers {

    public static final int AFTER_SKY = 0;
    public static final int AFTER_OPAQUE = 1;
    public static final int AFTER_ENTITIES = 2;
    public static final int AFTER_TRANSLUCENT = 3;
    public static final int LAST = 4;
    public static final int AFTER_HAND = 5;

    /** Bit per layer the listener draws in. */
    private static int wanted;

    /** renderBlockLayer calls so far in this world pass (the third is the cutout layer). */
    private static int blockLayers;

    /** The translucent layer is done and the last layer has not run yet. */
    private static boolean lastPending;

    private WorldLayers() {}

    /** The layers ({@code 1 << layer} bits) the listener draws in (set by the Loader). */
    public static void setWanted(int bits) {
        wanted = bits;
    }

    private static void draw(int layer) {
        if ((wanted & 1 << layer) == 0 || GameHooks.SINK == null || Showcase.active()) {
            return;
        }
        try {
            GameHooks.SINK.worldLayer(layer, GameHooksRender.partialTicks());
        } catch (Throwable e) {
            GameHooks.fail("worldLayer", e);
        }
    }

    /** After setupTerrain: a new world pass starts counting the terrain layers. */
    static void terrainSetup() {
        blockLayers = 0;
        lastPending = false;
    }

    static void afterSky() {
        draw(AFTER_SKY);
    }

    /** After each renderBlockLayer: solid, cutout mipped, cutout (then entities), translucent. */
    static void afterBlockLayer() {
        if (++blockLayers == 3) {
            draw(AFTER_OPAQUE);
        }
    }

    static void afterEntities() {
        draw(AFTER_ENTITIES);
    }

    /** The older renderWorld point: after the translucent layer. */
    static void afterTranslucent() {
        draw(AFTER_TRANSLUCENT);
        lastPending = true;
    }

    /**
     * Before each GlStateManager.clear of the world pass: the hand's depth clear ends the world.
     */
    static void beforeClear() {
        if (lastPending) {
            lastPending = false;
            draw(LAST);
        }
    }

    static void afterHand() {
        draw(AFTER_HAND);
    }
}
