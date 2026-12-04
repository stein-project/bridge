/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.bridge.hooks;

/**
 * Which of the hooks added for the typed events someone listens to (D16): the Loader turns each
 * flag on while it has a listener for the point and off when the last one leaves or is suspended.
 * With a flag off, the hook costs one static field read and calls nobody. Plain fields, written on
 * the game thread: a hook on another thread (packets) may see a change one packet late.
 */
public final class HookWanted {

    public static boolean tickStart;
    public static boolean frameStart;
    public static boolean world;
    public static boolean chunks;
    public static boolean entities;
    public static boolean keyPre;
    public static boolean mousePre;
    public static boolean mouseLook;
    public static boolean movementInput;
    public static boolean hotbar;
    public static boolean screenOpen;
    public static boolean screenInitPre;
    public static boolean screenPost;
    public static boolean screenBackground;
    public static boolean tooltip;
    public static boolean tooltipDraw;
    public static boolean debugLeft;
    public static boolean hudParts;
    public static boolean title;
    public static boolean cameraSetup;
    public static boolean hurtCamera;
    public static boolean viewBobbing;
    public static boolean handDraw;
    public static boolean particles;
    public static boolean packetIn;
    public static boolean packetOut;
    public static boolean interactBlock;
    public static boolean useItem;
    public static boolean livingUpdate;
    public static boolean missPenalty;
    public static boolean hitSlowdown;
    public static boolean playerMove;

    private HookWanted() {}
}
