/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.bridge.engine;

import dev.xavier.stein.bridge.core.Log;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.world.World;

/**
 * The block placing sound plays as the player places the block, as from 1.9 on, instead of a
 * network round trip later.
 *
 * <p>In 1.8.9 the client already places the block itself (ItemBlock.onItemUse runs on the client
 * world before the server answers), but the sound it plays there goes nowhere — the client world's
 * listener ignores it — and the player only hears the copy the server sends back
 * (S29PacketSoundEffect): with 100 ms of ping, the sound comes 100 ms after the block. Here the
 * client's call is played at once and remembered; the server's copy of that sound is then dropped
 * once, so it does not play twice. Other players' sounds are never held back (one echo per sound
 * played here, and only within {@link #ECHO_NANOS}). As in later versions, a placement the server
 * refuses still made its sound. {@code -Dsteinbridge.opt.vanillaPlaceSound=true} brings back
 * 1.8.9's behaviour.
 *
 * <p>The copy is recognised by the block's material, not the exact name, and at the block or at the
 * player: servers that place blocks with their own code (or translate a newer version's sounds)
 * send "dig.stone" for "step.stone", or play it where the player stands or at the block's corner,
 * and such a copy played twice.
 */
public final class PlaceSounds {
    private PlaceSounds() {}

    private static final boolean VANILLA = EngineOptions.VANILLA_PLACE_SOUND;

    /** How long the server's copy is waited for (generous: the round trip of a bad connection). */
    private static final long ECHO_NANOS = 3_000_000_000L;

    private static final boolean DEBUG = EngineOptions.DEBUG_PLACE_SOUND;

    /** At the block: its centre or any corner (the server sends eighths of a block). */
    private static final double NEAR_BLOCK = 1.0;

    /** At the player: around the feet, up to above the eyes. */
    private static final double NEAR_PLAYER = 1.0;

    private static final double PLAYER_BELOW = 0.5;
    private static final double PLAYER_ABOVE = 2.0;

    /** Sounds further than this from the player are not logged by the debug option. */
    private static final double DEBUG_RANGE = 8.0;

    private static final int SLOTS = 32;
    private static final String[] NAMES = new String[SLOTS];
    private static final double[] X = new double[SLOTS];
    private static final double[] Y = new double[SLOTS];
    private static final double[] Z = new double[SLOTS];
    private static final double[] PX = new double[SLOTS];
    private static final double[] PY = new double[SLOTS];
    private static final double[] PZ = new double[SLOTS];
    private static final long[] AT = new long[SLOTS];
    private static int next;

    /**
     * In place of world.playSoundEffect(...) in the placing items (ItemBlock, ItemSlab, ItemReed,
     * ItemSnow): on the client world, also played at once and remembered.
     */
    public static void placed(
            Object world, double x, double y, double z, Object sound, float volume, float pitch) {
        String name = (String) sound; // the rewritten call passes references as Object
        World w = (World) world;
        w.playSoundEffect(x, y, z, name, volume, pitch);
        if (VANILLA || !(w instanceof WorldClient client)) {
            return; // the server's world: its sound goes out to the players, as always
        }
        client.playSound(x, y, z, name, volume, pitch, false);
        int i = next;
        next = (next + 1) % SLOTS;
        NAMES[i] = material(name);
        X[i] = x;
        Y[i] = y;
        Z[i] = z;
        EntityPlayer p = Minecraft.getMinecraft().thePlayer;
        PX[i] = p != null ? p.posX : x;
        PY[i] = p != null ? p.posY : y;
        PZ[i] = p != null ? p.posZ : z;
        AT[i] = System.nanoTime();
        if (DEBUG) {
            Log.info(
                    "sound",
                    String.format(
                            "placed %s at %.2f %.2f %.2f (player %.2f %.2f %.2f)",
                            name, x, y, z, PX[i], PY[i], PZ[i]));
        }
    }

    /**
     * In place of world.playSound(...) in NetHandlerPlayClient.handleSoundEffect: a sound this
     * client already played (same name, same block, recent) is skipped once.
     */
    public static void received(
            Object world,
            double x,
            double y,
            double z,
            Object sound,
            float volume,
            float pitch,
            boolean distanceDelay) {
        String name = (String) sound;
        boolean echo = !VANILLA && echo(x, y, z, name);
        if (DEBUG) {
            debugReceived(x, y, z, name, volume, pitch, echo);
        }
        if (echo) {
            return;
        }
        ((WorldClient) world).playSound(x, y, z, name, volume, pitch, distanceDelay);
    }

    private static boolean echo(double x, double y, double z, String name) {
        long now = System.nanoTime();
        String material = null;
        for (int i = 0; i < SLOTS; i++) {
            String n = NAMES[i];
            if (n == null || now - AT[i] > ECHO_NANOS) {
                continue;
            }
            if (material == null) {
                material = material(name);
            }
            if (n.equals(material) && (atBlock(i, x, y, z) || atPlayer(i, x, y, z))) {
                NAMES[i] = null;
                return true;
            }
        }
        return false;
    }

    private static boolean atBlock(int i, double x, double y, double z) {
        return Math.abs(X[i] - x) <= NEAR_BLOCK
                && Math.abs(Y[i] - y) <= NEAR_BLOCK
                && Math.abs(Z[i] - z) <= NEAR_BLOCK;
    }

    private static boolean atPlayer(int i, double x, double y, double z) {
        double dy = y - PY[i];
        return Math.abs(PX[i] - x) <= NEAR_PLAYER
                && Math.abs(PZ[i] - z) <= NEAR_PLAYER
                && dy >= -PLAYER_BELOW
                && dy <= PLAYER_ABOVE;
    }

    /**
     * The block's material in a sound name: "dig.stone" and "step.stone" both give "stone". Only
     * the placing sounds are remembered, so this never matches an unrelated sound that merely
     * shares the word.
     */
    static String material(String name) {
        int dot = name.lastIndexOf('.');
        return dot < 0 ? name : name.substring(dot + 1);
    }

    private static void debugReceived(
            double x, double y, double z, String name, float volume, float pitch, boolean echo) {
        EntityPlayer p = Minecraft.getMinecraft().thePlayer;
        if (p == null
                || Math.abs(p.posX - x) > DEBUG_RANGE
                || Math.abs(p.posY - y) > DEBUG_RANGE
                || Math.abs(p.posZ - z) > DEBUG_RANGE) {
            return;
        }
        Log.info(
                "sound",
                String.format(
                        "server %s at %.2f %.2f %.2f (volume %.2f, pitch %.2f): %s",
                        name, x, y, z, volume, pitch, echo ? "copy, skipped" : "played"));
    }
}
