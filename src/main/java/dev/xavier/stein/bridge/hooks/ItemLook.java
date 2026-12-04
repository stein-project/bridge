/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.bridge.hooks;

/**
 * How an item stack looks in this frame, in one context: the model, the enchantment glint and a
 * tint. Kept per stack and context ({@link ItemLooks}) and filled once per frame.
 *
 * <p>The renderer caches stay valid because everything here is part of their keys already: the
 * model is compared by identity (the item model lists, the held-item templates), the glint is a
 * separate template, and the tint becomes the list's color. A listener that hands out the same
 * model objects and colors frame after frame costs nothing after the first frame.
 */
public final class ItemLook {

    /** Anything not listed below (item frames, thrown items, the armor stand's hands...). */
    public static final int CTX_OTHER = 0;

    /** A slot of a screen, the hotbar included. */
    public static final int CTX_GUI = 1;

    /** The camera player's hand, in first person. */
    public static final int CTX_FIRST_PERSON = 2;

    /** In an entity's hand, seen from outside (other players, the own one in third person). */
    public static final int CTX_THIRD_PERSON = 3;

    /** Dropped on the ground. */
    public static final int CTX_GROUND = 4;

    static final int CONTEXTS = 5;

    /** The glint: as the game decides, always, or never. */
    public static final int GLINT_GAME = 0;

    public static final int GLINT_ON = 1;
    public static final int GLINT_OFF = 2;

    /** The context this look is for ({@code CTX_*}); read only. */
    public int context;

    /** The model: in, the one the game (and the older model hook) chose; out, the one drawn. */
    public Object model;

    /** {@code GLINT_*}. */
    public int glint;

    /** RGB the whole model is multiplied by; 0 = the game's colors. */
    public int tint;

    /** The frame this look was filled in. */
    int frame = -1;

    /** The model the look was filled from (a resource reload changes it). */
    Object gameModel;

    /** Back to the game's look, with the game's model. */
    public void reset(Object model) {
        this.model = model;
        glint = GLINT_GAME;
        tint = 0;
    }
}
