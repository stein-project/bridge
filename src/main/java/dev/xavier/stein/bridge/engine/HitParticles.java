/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.bridge.engine;

import net.minecraft.client.multiplayer.PlayerControllerMP;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.SharedMonsterAttributes;
import net.minecraft.entity.player.EntityPlayer;

/**
 * The "always show sharpness particles" option: the enchanted-hit particles on every hit the local
 * player makes on a creature or a player, even with a weapon that has no damage enchantment.
 *
 * <p>The game's own hit (EntityPlayer.attackTargetEntityWithCurrentItem) calls
 * onEnchantmentCritical only when the held item adds damage against the target; on the local player
 * that call does nothing but spawn the particles. {@link #afterAttack} runs once the game's hit is
 * done (from the click's attack, GameHooksNet.attackEntity) and makes the same call when the game
 * skipped it for want of an enchantment. The packet, the damage, the knockback and the sprint are
 * the game's, untouched: it only adds particles on this client.
 */
public final class HitParticles {

    private static volatile boolean always;

    private HitParticles() {}

    /** The option (any thread; read on the client thread at the next hit). */
    public static void setAlways(boolean on) {
        always = on;
    }

    /**
     * After PlayerControllerMP.attackEntity, on the client thread: the particles the game would
     * show for an enchanted weapon, when it did not show them itself.
     */
    public static void afterAttack(Object controller, Object player, Object target) {
        if (!always
                || !(player instanceof EntityPlayer p)
                || !(target instanceof EntityLivingBase living)) {
            return;
        }
        // the same conditions as the game's hit, which a spectator does not make at all
        if (((PlayerControllerMP) controller).isSpectator()
                || !living.canAttackWithItem()
                || living.isDead
                || p.getEntityAttribute(SharedMonsterAttributes.attackDamage).getAttributeValue()
                        <= 0.0) {
            return;
        }
        // an enchanted weapon already had the game make them: twice would only be thicker
        if (EnchantmentHelper.getModifierForCreature(p.getHeldItem(), living.getCreatureAttribute())
                > 0.0F) {
            return;
        }
        p.onEnchantmentCritical((Entity) living);
    }
}
