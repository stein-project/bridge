/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.bridge.engine;

import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.client.network.NetHandlerPlayClient;
import net.minecraft.client.network.NetworkPlayerInfo;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;

/**
 * AbstractClientPlayer.getPlayerInfo, which also remembers that a player has no entry in the
 * server's player list until the list changes.
 *
 * <p>The game keeps the entry once found, but a player without one (an NPC, a bot, a player hidden
 * from the tab list) looks it up again by UUID in the connection's map on every call: the skin, the
 * skin type, the cape and the name tag ask several times per player per frame, 1.6% of the render
 * thread in a crowd. The map changes only when a player list packet is handled (and with a new
 * connection), so a miss is kept until then, with the version of the list it was seen in. {@code
 * -Dsteinbridge.opt.vanillaPlayerInfo=true} looks it up every time, as 1.8.9.
 */
public final class PlayerInfoCache {

    private static final boolean VANILLA = EngineOptions.VANILLA_PLAYER_INFO;

    // Field the patcher adds to AbstractClientPlayer (absent from the readable-name jar).
    private static final VarHandle MISS; // sbInfoMiss: the version a lookup found nothing in

    static {
        try {
            MISS =
                    MethodHandles.lookup()
                            .findVarHandle(AbstractClientPlayer.class, "sbInfoMiss", long.class);
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    /** The player list's version (game thread); 0 is never a version, so a new player misses. */
    private static long version = 1;

    private static Object handler;

    private PlayerInfoCache() {}

    /** Body of AbstractClientPlayer.getPlayerInfo(). */
    public static Object info(Object playerObj) {
        AbstractClientPlayer p = (AbstractClientPlayer) playerObj;
        NetworkPlayerInfo info = p.playerInfo;
        if (info != null) {
            return info;
        }
        NetHandlerPlayClient net = Minecraft.getMinecraft().getNetHandler();
        if (VANILLA) {
            info = net.getPlayerInfo(p.getUniqueID());
            p.playerInfo = info;
            return info;
        }
        if (net != handler) {
            handler = net;
            version++;
        }
        if ((long) MISS.get(p) == version) {
            return null;
        }
        info = net.getPlayerInfo(p.getUniqueID());
        p.playerInfo = info;
        if (info == null) {
            MISS.set(p, version);
        }
        return info;
    }

    /** After each player list packet is handled: every kept miss is looked up again. */
    public static void listChanged() {
        version++;
    }
}
