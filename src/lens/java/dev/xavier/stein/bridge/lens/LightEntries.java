/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.bridge.lens;

import static dev.xavier.stein.bridge.lens.VideoModel.tr;
import static dev.xavier.stein.bridge.lens.ZoomEntries.toggle;
import static dev.xavier.stein.bridge.lens.ZoomEntries.track;

import dev.xavier.stein.bridge.showcase.VideoSettings.Entry;

import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.GameSettings;

import org.lwjgl.opengl.Display;

import java.util.List;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleSupplier;
import java.util.function.IntSupplier;

/**
 * Options of the video settings ({@link VideoModel}) about the machine: the VSync with its fast
 * kind, and what a weak computer can leave out of the picture (LowDetail), all off by default.
 */
final class LightEntries {

    /** Distances in blocks; 0 = the game's, the farthest. */
    private static final double[] BLOCKS = {8, 16, 24, 32, 48, 0};

    private LightEntries() {}

    /**
     * The game's VSync: off, on and, where the window has it, fast. Elsewhere the choice is the
     * game's, on or off.
     */
    static void vsync(List<Entry> entries, LensConfig c) {
        GameSettings s = Minecraft.func_71410_x().field_71474_y;
        IntSupplier now =
                () -> !s.field_74352_v ? 0 : c.fastVsync && Display.fastVSyncAvailable() ? 2 : 1;
        entries.add(
                Entry.choice(
                        () -> tr(GameSettings.Options.ENABLE_VSYNC.func_74378_d()),
                        () ->
                                now.getAsInt() == 2
                                        ? tr("steinlens.vsync.fast")
                                        : tr(now.getAsInt() == 1 ? "options.on" : "options.off"),
                        () ->
                                tr(
                                        Display.fastVSyncAvailable()
                                                ? "steinlens.vsync.hint"
                                                : "steinlens.game.vsync.hint"),
                        null,
                        null,
                        () -> set(s, c, now.getAsInt(), 1),
                        () -> set(s, c, now.getAsInt(), -1)));
    }

    private static void set(GameSettings s, LensConfig c, int now, int step) {
        int next = Math.floorMod(now + step, Display.fastVSyncAvailable() ? 3 : 2);
        c.fastVsync = next == 2;
        if (s.field_74352_v != next > 0) {
            s.func_74306_a(GameSettings.Options.ENABLE_VSYNC, 1);
        }
    }

    static void lowDetail(List<Entry> entries, LensConfig c) {
        entries.add(
                blocks(
                        "steinlens.entityDistance",
                        () -> c.entityDistance,
                        v -> c.entityDistance = (int) v));
        entries.add(
                blocks(
                        "steinlens.tileDistance",
                        () -> c.tileDistance,
                        v -> c.tileDistance = (int) v));
        entries.add(
                blocks(
                        "steinlens.simplePlayers",
                        () -> c.simplePlayers,
                        v -> c.simplePlayers = (int) v));
        entries.add(
                toggle(
                        "steinlens.animatedTextures",
                        () -> c.animatedTextures,
                        () -> c.animatedTextures = !c.animatedTextures,
                        null,
                        null));
    }

    private static Entry blocks(String key, DoubleSupplier get, DoubleConsumer set) {
        return track(
                key,
                BLOCKS,
                get,
                set,
                v ->
                        v > 0
                                ? tr("steinlens.nametags.blocks", Math.round(v))
                                : tr("steinlens.default"),
                null);
    }
}
