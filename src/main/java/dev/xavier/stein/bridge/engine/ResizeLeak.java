/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.bridge.engine;

import net.minecraft.client.LoadingScreenRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.shader.Framebuffer;

import java.util.ArrayList;

/**
 * Fix for the video memory 1.8.9 loses on every window resize.
 *
 * <p>Minecraft.resize makes a new LoadingScreenRenderer, whose constructor makes a new Framebuffer
 * with a texture the size of the window, and drops the old one without deleting its framebuffer:
 * every resize, every switch to or from fullscreen, kept a screen-sized texture in video memory for
 * the rest of the session (1080p: 8 MB each; on the bench, 2 GB after a minute of resizing). The
 * old renderer's framebuffer is now deleted, not at once (a resize can happen while a loading
 * screen still draws through the old renderer, from updateDisplay) but after the next client tick,
 * which only runs in the game loop, when no loading screen is drawing. Nothing reads that
 * framebuffer afterwards, so nothing on screen changes. {@code
 * -Dsteinbridge.opt.vanillaResizeLeak=true} keeps 1.8.9's behaviour.
 */
public final class ResizeLeak {

    private static final boolean VANILLA = EngineOptions.VANILLA_RESIZE_LEAK;

    /** The framebuffers of the renderers resize replaced, deleted after the next tick. */
    private static final ArrayList<Framebuffer> PENDING = new ArrayList<>();

    private ResizeLeak() {}

    /** In place of new LoadingScreenRenderer(mc) in Minecraft.resize. */
    public static Object loadingScreen(Object mcObj) {
        Minecraft mc = (Minecraft) mcObj;
        LoadingScreenRenderer old = mc.loadingScreen;
        if (!VANILLA && old != null && old.framebuffer != null) {
            PENDING.add(old.framebuffer);
        }
        return new LoadingScreenRenderer(mc);
    }

    /** After each client tick (runTick, in the game loop only). */
    public static void afterTick() {
        if (PENDING.isEmpty()) {
            return;
        }
        for (int i = 0; i < PENDING.size(); i++) {
            PENDING.get(i).deleteFramebuffer();
        }
        PENDING.clear();
    }
}
