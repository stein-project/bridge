/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.bridge.hooks;

import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.multiplayer.PlayerControllerMP;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.network.NetworkManager;
import net.minecraft.network.Packet;
import net.minecraft.network.play.INetHandlerPlayClient;
import net.minecraft.util.BlockPos;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.Vec3;
import net.minecraft.world.World;

import java.util.List;

/**
 * The player-action side of {@link GameHooks} for the typed events: packets in and out, clicks on
 * blocks, using an item, the hotbar slot, the movement input, the player's living update, the hit's
 * slowdown, screens opening and item tooltips. Every hook asks its {@link HookWanted} flag first.
 */
final class GameHooksInput {

    /** The tick a right click on a block was cancelled: the item use that follows it is too. */
    private static int blockCancelledAt = -1;

    /** The hotbar slot the server was last told about (-1: none yet in this world). */
    private static int lastSlot = -1;

    private GameHooksInput() {}

    /**
     * In PacketLog.in (Packet.processPacket in NetworkManager.channelRead0), on the network thread:
     * a play packet from the server, which a listener can drop.
     */
    static boolean packetIn(Object packet, Object handler) {
        if (!HookWanted.packetIn || GameHooks.SINK == null) {
            return false;
        }
        if (!(handler instanceof INetHandlerPlayClient)) {
            return false; // the integrated server's side, or the login and status phases
        }
        try {
            return GameHooks.SINK.packetIn(packet);
        } catch (Throwable e) {
            GameHooks.fail("packetIn", e);
            return false;
        }
    }

    /**
     * In place of NetworkManager.sendPacket in NetHandlerPlayClient.addToSendQueue. Only on the
     * game thread: the network thread also sends through here (the keep-alive answer), and the
     * event is the game thread's, so those go out without it.
     */
    @SuppressWarnings("rawtypes")
    static void packetOut(Object manager, Object packet) {
        Object p = packet;
        if (HookWanted.packetOut
                && GameHooks.SINK != null
                && Minecraft.getMinecraft().isCallingFromMinecraftThread()) {
            try {
                p = GameHooks.SINK.packetOut(packet);
            } catch (Throwable e) {
                GameHooks.fail("packetOut", e);
                p = packet;
            }
            if (p == null) {
                return;
            }
        }
        ((NetworkManager) manager).sendPacket((Packet) p);
    }

    /**
     * In place of PlayerControllerMP.clickBlock (start breaking) in Minecraft.clickMouse and inside
     * PlayerControllerMP.onPlayerDamageBlock (holding the button on a block not being broken yet).
     * Cancelled: nothing starts and nothing is sent.
     */
    static boolean clickBlock(Object controller, Object pos, Object face) {
        if (leftCancelled(pos, face)) {
            return false;
        }
        return ((PlayerControllerMP) controller).clickBlock((BlockPos) pos, (EnumFacing) face);
    }

    /**
     * In place of PlayerControllerMP.onPlayerDamageBlock in Minecraft.sendClickBlockToController
     * (every tick the attack button is held on a block). In creative it breaks the block itself,
     * without clickBlock: that start goes through the listeners here. Cancelled, it returns false
     * (no hit particles, no swing) and nothing is sent. In survival it reaches clickBlock, which is
     * hooked inside it ({@link #clickBlock}).
     */
    static boolean damageBlock(Object controller, Object pos, Object face) {
        PlayerControllerMP c = (PlayerControllerMP) controller;
        if (HookWanted.interactBlock
                && GameHooks.SINK != null
                && !c.isNotCreative()
                && c.blockHitDelay <= 0
                && leftCancelled(pos, face)) {
            return false;
        }
        return c.onPlayerDamageBlock((BlockPos) pos, (EnumFacing) face);
    }

    /**
     * The tick (the player's age), player, block and answer of the last left click the listeners
     * heard (-1: none). The player is kept with the tick: a respawned player counts from 0 again.
     */
    private static int leftAt = -1;

    private static Object leftPlayer;
    private static Object leftPos;
    private static boolean leftAnswer;

    /**
     * Asks the listeners about a left click on the block, once per tick and block: the click and
     * the held button reach the game twice in the same tick (clickMouse, then
     * sendClickBlockToController), and both get the first answer.
     */
    private static boolean leftCancelled(Object pos, Object face) {
        if (!HookWanted.interactBlock || GameHooks.SINK == null) {
            return false;
        }
        int now = ticks();
        Object player = Minecraft.getMinecraft().thePlayer;
        if (leftAt == now && player == leftPlayer && pos.equals(leftPos)) {
            return leftAnswer;
        }
        boolean cancelled = false;
        try {
            cancelled = GameHooks.SINK.interactBlock(false, pos, face);
        } catch (Throwable e) {
            GameHooks.fail("interactBlock", e);
        }
        leftAt = now;
        leftPlayer = player;
        leftPos = pos;
        leftAnswer = cancelled;
        return cancelled;
    }

    /**
     * In place of PlayerControllerMP.onPlayerRightClick in Minecraft.rightClickMouse (a right click
     * on a block). Cancelled, the item use the game tries next in the same click is cancelled too.
     */
    static boolean rightClickBlock(
            Object controller,
            Object player,
            Object world,
            Object stack,
            Object pos,
            Object face,
            Object hit) {
        if (HookWanted.interactBlock && GameHooks.SINK != null) {
            try {
                if (GameHooks.SINK.interactBlock(true, pos, face)) {
                    blockCancelledAt = ticks();
                    return false;
                }
            } catch (Throwable e) {
                GameHooks.fail("interactBlock", e);
            }
        }
        return ((PlayerControllerMP) controller)
                .onPlayerRightClick(
                        (EntityPlayerSP) player,
                        (WorldClient) world,
                        (ItemStack) stack,
                        (BlockPos) pos,
                        (EnumFacing) face,
                        (Vec3) hit);
    }

    /** In place of PlayerControllerMP.sendUseItem in Minecraft.rightClickMouse. */
    static boolean useItem(Object controller, Object player, Object world, Object stack) {
        if (blockCancelledAt >= 0) {
            boolean same = blockCancelledAt == ticks();
            blockCancelledAt = -1;
            if (same) {
                return false;
            }
        }
        if (HookWanted.useItem && GameHooks.SINK != null) {
            try {
                if (GameHooks.SINK.useItem(stack)) {
                    return false;
                }
            } catch (Throwable e) {
                GameHooks.fail("useItem", e);
            }
        }
        return ((PlayerControllerMP) controller)
                .sendUseItem((EntityPlayer) player, (World) world, (ItemStack) stack);
    }

    private static int ticks() {
        EntityPlayerSP p = Minecraft.getMinecraft().thePlayer;
        return p == null ? 0 : p.ticksExisted;
    }

    /**
     * Before every PlayerControllerMP.syncCurrentPlayItem (each tick and before each click): a
     * change of the selected slot since the last one goes through the listeners, before the game
     * tells the server.
     */
    static void hotbarSync() {
        EntityPlayerSP p = Minecraft.getMinecraft().thePlayer;
        if (p == null) {
            lastSlot = -1;
            return;
        }
        int slot = p.inventory.currentItem;
        if (slot == lastSlot) {
            return;
        }
        int previous = lastSlot;
        if (previous >= 0 && HookWanted.hotbar && GameHooks.SINK != null) {
            try {
                int r = GameHooks.SINK.hotbarSelect(previous, slot);
                if (r != slot && r >= 0 && r < 9) {
                    p.inventory.currentItem = r;
                    slot = r;
                }
            } catch (Throwable e) {
                GameHooks.fail("hotbarSelect", e);
            }
        }
        lastSlot = slot;
    }

    /**
     * A new world: the slot starts over (the new controller tells the server again), and the last
     * left click's answer is forgotten.
     */
    static void worldChanged() {
        lastSlot = -1;
        leftAt = -1;
        leftPlayer = null;
        leftPos = null;
    }

    /** After MovementInput.updatePlayerMoveState in EntityPlayerSP.onLivingUpdate. */
    static void movementInput() {
        if (HookWanted.movementInput && GameHooks.SINK != null) {
            EntityPlayerSP p = Minecraft.getMinecraft().thePlayer;
            if (p != null) {
                try {
                    GameHooks.SINK.movementInput(p.movementInput);
                } catch (Throwable e) {
                    GameHooks.fail("movementInput", e);
                }
            }
        }
    }

    /**
     * In place of onLivingUpdate in EntityLivingBase.onUpdate (every living entity, on the client
     * and the integrated server): only the local player's is announced.
     */
    static void livingUpdate(Object entity) {
        EntityLivingBase e = (EntityLivingBase) entity;
        if (!HookWanted.livingUpdate
                || GameHooks.SINK == null
                || e != Minecraft.getMinecraft().thePlayer) {
            e.onLivingUpdate();
            return;
        }
        try {
            GameHooks.SINK.livingUpdate(e, false);
        } catch (Throwable t) {
            GameHooks.fail("livingUpdate", t);
        }
        e.onLivingUpdate();
        try {
            GameHooks.SINK.livingUpdate(e, true);
        } catch (Throwable t) {
            GameHooks.fail("livingUpdate", t);
        }
    }

    /**
     * Before super.onLivingUpdate in EntityPlayerSP.onLivingUpdate (engine.Sprint, patcher rule):
     * the player's decisions for the tick are made and the game is about to move it.
     */
    static void playerMove() {
        if (HookWanted.playerMove && GameHooks.SINK != null) {
            EntityPlayerSP p = Minecraft.getMinecraft().thePlayer;
            if (p != null) {
                try {
                    GameHooks.SINK.playerMove(p);
                } catch (Throwable e) {
                    GameHooks.fail("playerMove", e);
                }
            }
        }
    }

    /** The player's hit is stopping the sprint (engine.Sprint): what the listeners keep. */
    static int hitSlowdown() {
        if (HookWanted.hitSlowdown && GameHooks.SINK != null) {
            try {
                return GameHooks.SINK.hitSlowdown();
            } catch (Throwable e) {
                GameHooks.fail("hitSlowdown", e);
            }
        }
        return 0;
    }

    /**
     * In place of every Minecraft.displayGuiScreen (the game's, the Bridge rules' and the mods'):
     * the listeners can replace the screen or keep the current one.
     */
    static void displayScreen(Object mc, Object screen) {
        Minecraft m = (Minecraft) mc;
        Object s = screen;
        if (HookWanted.screenOpen && GameHooks.SINK != null) {
            try {
                s = GameHooks.SINK.screenOpen(m.currentScreen, screen);
            } catch (Throwable e) {
                GameHooks.fail("screenOpen", e);
                s = screen;
            }
            if (s == HookSink.KEEP_SCREEN) {
                return;
            }
        }
        m.displayGuiScreen((GuiScreen) s);
    }

    /** In place of every ItemStack.getTooltip: the listeners can change the lines. */
    static Object tooltip(Object stack, Object player, boolean advanced) {
        List<String> lines = ((ItemStack) stack).getTooltip((EntityPlayer) player, advanced);
        if (HookWanted.tooltip && GameHooks.SINK != null) {
            try {
                GameHooks.SINK.tooltip(stack, lines, advanced);
            } catch (Throwable e) {
                GameHooks.fail("tooltip", e);
            }
        }
        if (HookWanted.tooltipDraw) {
            GameHooksHud.tooltipBuilt(stack, lines);
        }
        return lines;
    }
}
