/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.gfx;

/**
 * The damage color (the red a player or mob flashes when hit, which the player can change in the
 * video settings) and a mod's tint drawn over it ({@code EntityAppearance.tintOverDamage}) as one
 * overlay color and strength, the form the entity shaders blend: pure math, nothing of the game, so
 * the build's SanityTest checks it.
 */
public final class SteinOverDamage {

    /** The strength of the game's damage red (setBrightness: 1, 0, 0, 0.3). */
    static final float RED = 0.3F;

    /** The game's damage color, RGB. */
    public static final int GAME_COLOR = 0xFF0000;

    /** The damage color in use: r, g, b and strength. Set on the client thread, read on it. */
    private static float dr = 1.0F;

    private static float dg = 0.0F;
    private static float db = 0.0F;
    private static float da = RED;

    private SteinOverDamage() {}

    /**
     * The damage color from now on: {@code rgb} and {@code strength}, a fraction of the game's (1 =
     * the game's 0.3, 0 = no flash). {@code configure(GAME_COLOR, 1)} is the game's red.
     */
    public static void configure(int rgb, float strength) {
        dr = (rgb >> 16 & 255) / 255f;
        dg = (rgb >> 8 & 255) / 255f;
        db = (rgb & 255) / 255f;
        da = RED * Math.max(0.0F, Math.min(1.0F, strength));
    }

    /** The damage color in use into {@code out}: r, g, b, strength. No allocation. */
    public static void damage(float[] out) {
        out[0] = dr;
        out[1] = dg;
        out[2] = db;
        out[3] = da;
    }

    /** {@link #overDamage(int, float, float, float, float, float[])} over the color in use. */
    public static void overDamage(int tint, float[] out) {
        overDamage(tint, dr, dg, db, da, out);
    }

    /**
     * The damage color (r, g, b, strength d) with {@code tint} drawn over it, as one color and
     * strength: {@code mix(mix(c, damage, d), tint, s) == mix(c, out.rgb, out.a)}. No allocation.
     *
     * @param tint ARGB, the alpha is the strength
     * @param out r, g, b, strength
     */
    public static void overDamage(int tint, float r, float g, float b, float d, float[] out) {
        float s = (tint >>> 24) / 255f;
        float under = d * (1f - s);
        float a = under + s; // 1 - (1 - d) * (1 - s)
        if (a <= 0f) {
            out[0] = r;
            out[1] = g;
            out[2] = b;
            out[3] = 0f;
            return;
        }
        out[0] = (under * r + s * ((tint >> 16 & 255) / 255f)) / a;
        out[1] = (under * g + s * ((tint >> 8 & 255) / 255f)) / a;
        out[2] = (under * b + s * ((tint & 255) / 255f)) / a;
        out[3] = a;
    }
}
