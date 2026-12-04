/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.gfx;

/**
 * A mod's tint drawn over the damage red ({@code EntityAppearance.tintOverDamage}) as one overlay
 * color and strength, the form the entity shaders blend: pure math, nothing of the game, so the
 * build's SanityTest checks it.
 */
public final class SteinOverDamage {

    /** The strength of the game's damage red (setBrightness: 1, 0, 0, 0.3). */
    static final float RED = 0.3F;

    private SteinOverDamage() {}

    /**
     * The damage red with {@code tint} drawn over it, as one color and strength: {@code mix(mix(c,
     * red, 0.3), tint, s) == mix(c, out.rgb, out.a)}. No allocation.
     *
     * @param tint ARGB, the alpha is the strength
     * @param out r, g, b, strength
     */
    public static void overDamage(int tint, float[] out) {
        float s = (tint >>> 24) / 255f;
        float red = RED * (1f - s);
        float a = red + s; // 1 - 0.7 * (1 - s)
        out[0] = (red + s * ((tint >> 16 & 255) / 255f)) / a;
        out[1] = s * ((tint >> 8 & 255) / 255f) / a;
        out[2] = s * ((tint & 255) / 255f) / a;
        out[3] = a;
    }
}
