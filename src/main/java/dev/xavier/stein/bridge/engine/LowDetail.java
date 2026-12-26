/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.bridge.engine;

import dev.xavier.stein.bridge.hooks.EntityLook;

import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.entity.Entity;
import net.minecraft.entity.boss.IBossDisplayData;
import net.minecraft.entity.item.EntityTNTPrimed;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.projectile.EntityArrow;
import net.minecraft.entity.projectile.EntityFireball;
import net.minecraft.tileentity.TileEntity;

/**
 * What a weak computer can leave out of the picture, each part an option that starts off (the Lens
 * video settings): far entities, far chests and signs, the equipment of far players and the moving
 * textures.
 *
 * <p>All of it is only the picture: entities keep ticking, can be hit and are told to mods as
 * before. Players, bosses and what can hurt from afar (arrows, fireballs, lit TNT) are never left
 * out by the entity distance, so the option hides nobody in a fight.
 */
public final class LowDetail {

    /** What a far player is drawn without. */
    private static final int FAR_PARTS =
            EntityLook.PART_HELMET
                    | EntityLook.PART_CHESTPLATE
                    | EntityLook.PART_LEGGINGS
                    | EntityLook.PART_BOOTS
                    | EntityLook.PART_HELD_ITEM
                    | EntityLook.PART_CAPE;

    // Squared distances in blocks; 0 = as the game draws.
    private static double entitySquared;
    private static double tileSquared;
    private static double playerSquared;

    private static boolean stillTextures;

    /** The parts the entity being drawn now goes without, for being far (EntityLook bits). */
    private static int parts;

    private LowDetail() {}

    /** The distances in blocks (0: the game's) and whether the moving textures stand still. */
    public static void configure(int entities, int tiles, int players, boolean still) {
        entitySquared = (double) entities * entities;
        tileSquared = (double) tiles * tiles;
        playerSquared = (double) players * players;
        stillTextures = still;
    }

    /** Whether the entity, at this squared distance from the camera, is left out. */
    static boolean entityTooFar(Object entity, double distanceSquared) {
        return entitySquared > 0.0
                && distanceSquared > entitySquared
                && !(entity instanceof EntityPlayer)
                && !(entity instanceof IBossDisplayData)
                && !(entity instanceof EntityFireball)
                && !(entity instanceof EntityArrow)
                && !(entity instanceof EntityTNTPrimed)
                && ((Entity) entity).riddenByEntity == null;
    }

    /** The entity's draw begins: returns what {@link #end} takes back. */
    static int begin(Object entity, double distanceSquared) {
        int outer = parts;
        parts =
                playerSquared > 0.0
                                && distanceSquared > playerSquared
                                && entity instanceof EntityPlayer
                        ? FAR_PARTS
                        : 0;
        return outer;
    }

    static void end(int outer) {
        parts = outer;
    }

    /** The parts the entity being drawn goes without (EntityLook bits), besides the mods'. */
    public static int hiddenParts() {
        return parts;
    }

    /** Whether the tile entity, seen from this point, is past the chosen distance. */
    public static boolean tileTooFar(Object tile, double x, double y, double z) {
        return tileSquared > 0.0 && ((TileEntity) tile).getDistanceSq(x, y, z) > tileSquared;
    }

    // ---- hook (patcher/redirects-mods.tsv) ----

    /** TextureMap.updateAnimations in tick: with still textures, the frame shown stays. */
    public static void updateAnimations(Object atlas) {
        if (!stillTextures) {
            ((TextureMap) atlas).updateAnimations();
        }
    }
}
