/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.bridge.trace;

import dev.xavier.stein.bridge.bench.BenchOptions;
import dev.xavier.stein.bridge.core.SteinLog;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.resources.I18n;

import java.util.Locale;

/**
 * The diagnostic badge: while something is watching the game (the flight recording, a subject of
 * the Stein log, the benchmark), a small box in the top right corner, over the HUD and over every
 * screen, says what is on and shows a few live figures — frames per second, the longest frame of
 * the last second, garbage collection per second, memory and the hitches so far. Nobody forgets a
 * recording on, and a screenshot sent with a report already carries the numbers. With F3 open it
 * moves to the bottom right, out of the debug text's way. Drawn once per frame, after everything
 * else (the game's toasts too), and only when on.
 */
public final class DiagBadge {

    private static final int BACKGROUND = 0xE6101014;
    private static final int TEXT = 0xFFE8E4D8;
    private static final int MUTED = 0xFFA8A49A;
    private static final int RECORDING = 0xFFE0453A;
    private static final float SCALE = 0.75F;

    private static long secondAt;
    private static long gcAt;
    private static long gcPerSecond;
    private static String figures = "";

    private DiagBadge() {}

    /** Is anything on that the badge reports? */
    public static boolean on() {
        if (Flight.running() || BenchOptions.ON) {
            return true;
        }
        for (SteinLog.Topic t : SteinLog.Topic.values()) {
            if (SteinLog.on(t)) {
                return true;
            }
        }
        return false;
    }

    /** The frame is drawn, the game's toasts included (GameHooks.frameDrawn). */
    public static void draw() {
        Minecraft mc = Minecraft.getMinecraft();
        if (!on() || mc.fontRendererObj == null || mc.entityRenderer == null) {
            return;
        }
        mc.entityRenderer.setupOverlayRendering(); // the toast may have left its own scale
        FontRenderer font = mc.fontRendererObj;
        String status = status();
        String numbers = figures();
        ScaledResolution sr = new ScaledResolution(mc);
        int w = Math.max(font.getStringWidth(status), font.getStringWidth(numbers)) + 8;
        boolean recording = Flight.running();
        if (recording) {
            w += 7;
        }
        int h = 23;
        float width = sr.getScaledWidth() / SCALE;
        float height = sr.getScaledHeight() / SCALE;
        int x = (int) width - w - 3;
        int y = mc.gameSettings.showDebugInfo ? (int) height - h - 3 : 3;
        GlStateManager.pushMatrix();
        GlStateManager.scale(SCALE, SCALE, 1.0F);
        Gui.drawRect(x, y, x + w, y + h, BACKGROUND);
        int tx = x + 4;
        if (recording && (System.currentTimeMillis() / 600L) % 2L == 0L) {
            Gui.drawRect(tx, y + 4, tx + 4, y + 8, RECORDING);
        }
        if (recording) {
            tx += 7;
        }
        GlStateManager.enableBlend();
        font.drawStringWithShadow(status, tx, y + 3, TEXT);
        font.drawStringWithShadow(numbers, x + 4, y + 13, MUTED);
        GlStateManager.popMatrix();
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
    }

    /** What is on, in the player's language. */
    private static String status() {
        StringBuilder b = new StringBuilder();
        if (Flight.running()) {
            b.append(I18n.format("steinbridge.diag.recording"));
        }
        StringBuilder topics = new StringBuilder();
        for (SteinLog.Topic t : SteinLog.Topic.values()) {
            if (SteinLog.on(t)) {
                if (topics.length() > 0) {
                    topics.append(", ");
                }
                topics.append(I18n.format("steinbridge.diag.topic." + t.key));
            }
        }
        if (topics.length() > 0) {
            if (b.length() > 0) {
                b.append("  |  ");
            }
            b.append(I18n.format("steinbridge.diag.log", topics));
        }
        if (BenchOptions.ON) {
            if (b.length() > 0) {
                b.append("  |  ");
            }
            b.append(I18n.format("steinbridge.diag.bench"));
        }
        return b.toString();
    }

    /** The live figures, rebuilt once a second. */
    private static String figures() {
        long now = System.nanoTime();
        if (now - secondAt < 1_000_000_000L && !figures.isEmpty()) {
            return figures;
        }
        long gc = Hitches.gcMillis();
        gcPerSecond = secondAt == 0L ? 0L : gc - gcAt;
        gcAt = gc;
        secondAt = now;
        figures =
                I18n.format(
                        "steinbridge.diag.figures",
                        Minecraft.getDebugFPS(),
                        String.format(Locale.ROOT, "%.1f", Hitches.worstMs()),
                        gcPerSecond,
                        Memory.usedMb(),
                        Memory.maxMb(),
                        Hitches.count());
        return figures;
    }
}
