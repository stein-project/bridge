/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.bridge.engine;

import dev.xavier.stein.bridge.core.Log;
import dev.xavier.stein.bridge.hooks.GameHooksPoints;

import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.MovementInput;

/**
 * The player's sprint around two of the game's points, where the Loader API's events act (the
 * Loader API's {@code Gameplay} helpers are built on them):
 *
 * <ul>
 *   <li>before super.onLivingUpdate in EntityPlayerSP.onLivingUpdate (patcher rule): the input,
 *       sprint and flight of the tick are decided and the game is about to move the player ({@code
 *       PlayerMove});
 *   <li>the {@code setSprinting(false)} at the end of the hit (patcher rule, only that call site):
 *       the 1.8 "sprint reset" and the 0.6 brake ({@code HitSlowdown}).
 * </ul>
 */
public final class Sprint {

    private static final double HIT_SLOWDOWN = 0.6;

    private Sprint() {}

    /**
     * In place of the {@code setSprinting} inside the hit (patcher rule, only at that call site).
     *
     * <p>1.8 drops sprinting on every hit that knocks back ({@code setSprinting(false)} at the end
     * of {@code attackTargetEntityWithCurrentItem}), right after multiplying the horizontal speed
     * by 0.6. The listeners of the hit ({@code HitSlowdown}) may keep the sprint and, with it, the
     * speed; everything else passes the same, including turning on and turning off from anywhere
     * else in the game.
     */
    public static void sprintOnHit(Object player, boolean value) {
        int kept = !value && player instanceof EntityPlayerSP ? GameHooksPoints.hitSlowdown() : 0;
        if ((kept & 1) != 0) {
            if ((kept & 2) != 0) {
                // The hit has just done motionX *= 0.6 and motionZ *= 0.6 (the two lines before
                // this call).
                Entity e = (Entity) player;
                e.motionX = e.motionX / HIT_SLOWDOWN;
                e.motionZ = e.motionZ / HIT_SLOWDOWN;
            }
            return;
        }
        ((EntityPlayer) player).setSprinting(value);
    }

    /**
     * {@code -Dsteinbridge.diag.sprintLog=true}: every second, the ground speed and whether it is
     * sprinting (with or without the option).
     */
    private static final boolean LOG = EngineOptions.SPRINT_LOG;

    private static int logTicks;
    private static int logSprinting;
    private static double logDistance;
    private static double logLastX = Double.NaN;
    private static double logLastZ;

    /**
     * Before super.onLivingUpdate in EntityPlayerSP.onLivingUpdate (patcher rule): on every player
     * tick.
     */
    public static void beforeLivingUpdate() {
        GameHooksPoints.playerMove();
        if (LOG) {
            log(); // after the decision: the state with which the player will move this tick
        }
    }

    private static void log() {
        try {
            EntityPlayerSP p = Minecraft.getMinecraft().thePlayer;
            if (p == null) {
                return;
            }
            // Before this tick's movement: the position minus the previous tick's = what it
            // walked in it (the game's lastTickPos was already set equal to the position at the
            // start of the tick).
            double x = p.posX;
            double z = p.posZ;
            if (!Double.isNaN(logLastX)) {
                double dx = x - logLastX;
                double dz = z - logLastZ;
                logDistance += Math.min(2.0, Math.sqrt(dx * dx + dz * dz)); // /tp does not count
            }
            logLastX = x;
            logLastZ = z;
            if (p.isSprinting()) {
                logSprinting++;
            }
            if (++logTicks >= 20) {
                MovementInput input = p.movementInput;
                Log.info(
                        "diag",
                        "sprint: %.3f blocks/tick, sprinting %d/20, forward %.1f strafe %.1f",
                        logDistance / logTicks,
                        logSprinting,
                        input.moveForward,
                        input.moveStrafe);
                logTicks = 0;
                logSprinting = 0;
                logDistance = 0.0;
            }
        } catch (Throwable t) {
            // diagnostics only
        }
    }
}
