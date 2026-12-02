/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.bridge.hooks;

import dev.xavier.stein.bridge.core.Log;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ScaledResolution;

/**
 * The game's HUD parts as the hooks name them ({@link HookSink#hudElement}), and the calls around
 * each one the game draws in its own place. The parts the Stein Loader's HUD grid takes over are
 * announced by the grid, with the box they have there; these are only the ones left to the game.
 *
 * <p>Each part is one call of the game: health, armor, hunger and air are drawn by a single method
 * (renderPlayerStats), so they are one part, {@link #STATUS}. The boxes are the game's own places
 * (the scoreboard's and the Tab list's depend on their content and are approximate).
 */
public final class HudParts {

    public static final int CROSSHAIR = 0;
    public static final int HOTBAR = 1;
    public static final int STATUS = 2;
    public static final int EXPERIENCE = 3;
    public static final int JUMP_BAR = 4;
    public static final int ITEM_NAME = 5;
    public static final int BOSS = 6;
    public static final int SCOREBOARD = 7;
    public static final int ACTION_BAR = 8;
    public static final int CHAT = 9;
    public static final int PLAYER_LIST = 10;
    public static final int PUMPKIN = 11;
    public static final int PORTAL = 12;
    public static final int DEBUG = 13;

    /** The crosshair was announced this frame and its "after" is still due. */
    private static boolean crosshairOpen;

    private static int failures;

    private HudParts() {}

    /** Should parts be announced at all (someone listens)? */
    static boolean wanted() {
        return HookWanted.hudParts && GameHooks.SINK != null;
    }

    /** Before a part: true skips it. */
    static boolean pre(int part, int x, int y, int w, int h) {
        try {
            return GameHooks.SINK.hudElement(
                    part, false, x, y, w, h, GameHooksRender.partialTicks());
        } catch (Throwable e) {
            fail(e);
            return false;
        }
    }

    /** After a part. */
    static void post(int part, int x, int y, int w, int h) {
        try {
            GameHooks.SINK.hudElement(part, true, x, y, w, h, GameHooksRender.partialTicks());
        } catch (Throwable e) {
            fail(e);
        }
    }

    /** The screen's scaled size of the part being announced, set by {@link #size}. */
    static int width;

    static int height;

    /**
     * The scaled size computed without the frame's ScaledResolution, and what it was computed from
     * (window size, GUI scale, forced Unicode font): recomputed only when one of these changes.
     */
    private static int ownWidth;

    private static int ownHeight;
    private static int fromWidth = -1;
    private static int fromHeight = -1;
    private static int fromScale = -1;
    private static boolean fromUnicode;

    /**
     * Takes the screen's scaled size from the frame's ScaledResolution, or else from the window
     * (with no allocation while the window and the GUI scale stay).
     */
    static void size(Object resolution) {
        if (resolution instanceof ScaledResolution r) {
            width = r.getScaledWidth();
            height = r.getScaledHeight();
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        boolean unicode = mc.isUnicode();
        if (mc.displayWidth != fromWidth
                || mc.displayHeight != fromHeight
                || mc.gameSettings.guiScale != fromScale
                || unicode != fromUnicode) {
            ScaledResolution r = new ScaledResolution(mc);
            ownWidth = r.getScaledWidth();
            ownHeight = r.getScaledHeight();
            fromWidth = mc.displayWidth;
            fromHeight = mc.displayHeight;
            fromScale = mc.gameSettings.guiScale;
            fromUnicode = unicode;
        }
        width = ownWidth;
        height = ownHeight;
    }

    /** The crosshair is about to be drawn (it has no call of its own: its after comes later). */
    static boolean crosshairPre() {
        size(null);
        if (pre(CROSSHAIR, width / 2 - 7, height / 2 - 7, 16, 16)) {
            return true;
        }
        crosshairOpen = true;
        return false;
    }

    /** The next part after the crosshair started (the boss bar): the crosshair's after. */
    static void crosshairDone() {
        if (crosshairOpen) {
            crosshairOpen = false;
            if (wanted()) {
                post(CROSSHAIR, width / 2 - 7, height / 2 - 7, 16, 16);
            }
        }
    }

    private static void fail(Throwable e) {
        if (failures++ < Sinks.MAX_REPORTED_FAILURES) {
            Log.error("hooks", "listener error in hudElement", e);
        }
    }
}
