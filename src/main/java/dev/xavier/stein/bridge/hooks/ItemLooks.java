/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.bridge.hooks;

import net.minecraft.item.ItemStack;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;

/**
 * The frame's {@link ItemLook} of each stack, per context: asked of the listeners when the game
 * picks the stack's model (every item draw starts there), kept in a field the patcher adds to
 * ItemStack, and read again by the glint and the color of the same draw.
 *
 * <p>The context comes from the call site that picks the model: a screen slot, a dropped item, or
 * an entity's hand (first or third person, from the transform the game passes). The Stein GFX held
 * item asks for the third person itself.
 *
 * <p>Nobody listening ({@link #setActive} false, the default): one static read per draw. Game
 * thread only.
 */
public final class ItemLooks {

    private static final VarHandle LOOKS; // ItemStack.sbLook, an ItemLook[] by context

    static {
        try {
            LOOKS =
                    MethodHandles.privateLookupIn(ItemStack.class, MethodHandles.lookup())
                            .findVarHandle(ItemStack.class, "sbLook", Object.class);
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private static boolean active;
    private static int frame;

    /** The context the next model choice is for; -1 = {@link ItemLook#CTX_OTHER}. */
    private static int expected = -1;

    /** The look of the draw in progress, and its stack (the glint and the color read it). */
    private static ItemLook current;

    private static Object currentStack;

    private ItemLooks() {}

    /** Whether any listener describes item looks (set by the Loader). */
    public static void setActive(boolean on) {
        active = on;
        frame++;
    }

    /** End of the frame: every look is asked again, and no stack is kept alive. */
    static void frameEnd() {
        frame++;
        current = null;
        currentStack = null;
    }

    /** The next model choice is for this context ({@code ItemLook.CTX_*}). */
    public static void expect(int context) {
        expected = context;
    }

    /**
     * The model to draw the stack with: the game's choice (already through the older model hook) or
     * the look's. Starts the draw's look.
     */
    static Object model(Object stack, Object gameModel) {
        int ctx = expected >= 0 ? expected : ItemLook.CTX_OTHER;
        expected = -1;
        if (!active || GameHooks.SINK == null || stack == null) {
            current = null;
            currentStack = null;
            return gameModel;
        }
        ItemLook[] all = (ItemLook[]) LOOKS.get(stack);
        if (all == null) {
            all = new ItemLook[ItemLook.CONTEXTS];
            LOOKS.set(stack, all);
        }
        ItemLook look = all[ctx];
        if (look == null) {
            look = new ItemLook();
            look.context = ctx;
            all[ctx] = look;
        }
        if (look.frame != frame || look.gameModel != gameModel) {
            look.reset(gameModel);
            look.gameModel = gameModel;
            look.frame = frame;
            try {
                GameHooks.SINK.itemLook(stack, look);
            } catch (Throwable e) {
                look.reset(gameModel);
                GameHooks.fail("itemLook", e);
            }
        }
        current = look;
        currentStack = stack;
        return look.model != null ? look.model : gameModel;
    }

    /** The look of the draw in progress for this stack, or null. */
    private static ItemLook lookOf(Object stack) {
        return current != null && currentStack == stack ? current : null;
    }

    /** In place of ItemStack.hasEffect where the item is drawn: the glint the look asks for. */
    public static boolean hasEffect(Object stack) {
        boolean game = ((ItemStack) stack).hasEffect();
        ItemLook look = lookOf(stack);
        if (look == null || look.glint == ItemLook.GLINT_GAME) {
            return game;
        }
        return look.glint == ItemLook.GLINT_ON;
    }

    /** The color the stack's model is drawn with in place of the game's -1, or -1. */
    public static int color(Object stack) {
        ItemLook look = lookOf(stack);
        return look == null || look.tint == 0 ? -1 : 0xFF000000 | look.tint;
    }
}
