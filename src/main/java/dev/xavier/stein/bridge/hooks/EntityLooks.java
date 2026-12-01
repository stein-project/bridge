/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.bridge.hooks;

import net.minecraft.entity.Entity;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;

/**
 * The frame's {@link EntityLook} of each entity: asked of the listeners the first time a renderer
 * path needs it in a frame, and read from the entity's own field after that.
 *
 * <p>Before this, the visibility alone was asked about five times per entity per frame (the hidden
 * check, then the ghost check at each of the game's call sites), and the tint and the name once
 * more each; now each listener runs once per entity per frame, whatever path draws it.
 *
 * <p>Nobody listening ({@link #setActive} false, the default): every hook reads {@link
 * EntityLook#NONE} after one static read, and the entity's field is never touched.
 *
 * <p>Game thread only (the entity passes and the name labels).
 */
public final class EntityLooks {

    // The field the patcher adds to Entity: not in the game classes the Bridge compiles against.
    private static final VarHandle LOOK; // Entity.sbLook

    static {
        try {
            LOOK =
                    MethodHandles.privateLookupIn(Entity.class, MethodHandles.lookup())
                            .findVarHandle(Entity.class, "sbLook", Object.class);
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private static boolean active;

    /** Goes up at the end of every frame: a look from an earlier frame is asked again. */
    private static int frame;

    private EntityLooks() {}

    /**
     * Whether any listener describes looks. The Loader sets it when a mod registers or removes a
     * description (or overrides one of the old per-entity events).
     */
    public static void setActive(boolean on) {
        active = on;
        frame++;
    }

    /** Is anyone describing looks? */
    public static boolean active() {
        return active;
    }

    /** End of the frame (Display.update): every look is asked again in the next one. */
    static void frameEnd() {
        frame++;
    }

    /**
     * Forgets this frame's looks: a listener changed what it answers (an option) and wants it seen
     * at once, still in this frame.
     */
    public static void invalidate() {
        frame++;
    }

    /** This frame's look of the entity; {@link EntityLook#NONE} when nobody describes looks. */
    public static EntityLook of(Object entity) {
        if (!active || GameHooks.SINK == null || entity == null) {
            return EntityLook.NONE;
        }
        EntityLook look = (EntityLook) LOOK.get(entity);
        if (look == null) {
            look = new EntityLook();
            LOOK.set(entity, look);
        } else if (look.frame == frame) {
            return look;
        }
        look.reset();
        look.frame = frame;
        try {
            GameHooks.SINK.entityLook(entity, look);
        } catch (Throwable e) {
            look.reset();
            GameHooks.fail("entityLook", e);
        }
        return look;
    }
}
