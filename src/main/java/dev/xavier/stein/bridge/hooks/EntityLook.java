/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.bridge.hooks;

/**
 * How an entity looks in this frame, as the listeners described it: visible, a ghost or hidden; the
 * tint; the outline color; which parts are left out; the visual scale; and its name label's style
 * slot and decorations.
 *
 * <p>One per entity, kept in a field the patcher adds to Entity and filled once per frame ({@link
 * EntityLooks#of}); every renderer path of the frame (the game's own, the Stein GFX player pose,
 * the mobs' instancer, the name labels) reads the same answer. The listener writes the public
 * fields; the defaults are the game's look.
 */
public final class EntityLook {

    /** Drawn as the game draws it. */
    public static final int VISIBLE = 0;

    /** Drawn faint, without writing depth, without armor, held item, cape, fire or particles. */
    public static final int GHOST = 1;

    /** Not drawn at all: body, armor, name and shadow. */
    public static final int HIDDEN = 2;

    /** Part bits for {@link #hiddenParts}: the four armor slots, from the head down. */
    public static final int PART_HELMET = 1;

    public static final int PART_CHESTPLATE = 1 << 1;
    public static final int PART_LEGGINGS = 1 << 2;
    public static final int PART_BOOTS = 1 << 3;
    public static final int PART_HELD_ITEM = 1 << 4;
    public static final int PART_CAPE = 1 << 5;
    public static final int PART_NAME_LABEL = 1 << 6;

    /** The game's own F3+B box. */
    public static final int PART_GAME_HITBOX = 1 << 7;

    /** The ghost's default alpha (the game uses 15% for an invisible teammate). */
    public static final float GHOST_ALPHA = 0.08F;

    /** A look nobody changed: what the hooks read when no listener asked for looks. */
    static final EntityLook NONE = new EntityLook();

    /** {@link #VISIBLE}, {@link #GHOST} or {@link #HIDDEN}. */
    public int visibility;

    /** The ghost's alpha, 0.01 to 1. */
    public float ghostAlpha = GHOST_ALPHA;

    /**
     * Tint ARGB, the alpha is how strong; 0 = none. The damage red wins unless {@link
     * #tintOverDamage}.
     */
    public int tint;

    /** The tint stays on while the entity is red from damage, mixed over the red. */
    public boolean tintOverDamage;

    /** Outline color ARGB; 0 = none. */
    public int outline;

    /** PART_* bits of what is left out. */
    public int hiddenParts;

    /** Visual size, 1 = the game's. Only the picture: the hit box stays the same. */
    public float scale = 1.0F;

    /** The name label's style slot ({@code NameStyle}); 0 = the global style. */
    public int labelStyle;

    /** Text before and after the name on the label, and a second line above it; null = none. */
    public String labelBefore;

    public String labelAfter;
    public String labelLine2;

    /** The frame this look was filled in ({@link EntityLooks}). */
    int frame = -1;

    /** Back to the game's look. */
    public void reset() {
        visibility = VISIBLE;
        ghostAlpha = GHOST_ALPHA;
        tint = 0;
        tintOverDamage = false;
        outline = 0;
        hiddenParts = 0;
        scale = 1.0F;
        labelStyle = 0;
        labelBefore = null;
        labelAfter = null;
        labelLine2 = null;
    }

    /** Is a part left out? */
    public boolean hides(int part) {
        return (hiddenParts & part) != 0;
    }
}
