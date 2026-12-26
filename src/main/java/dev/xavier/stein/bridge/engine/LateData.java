/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.bridge.engine;

import net.minecraft.entity.DataWatcher;

import org.apache.logging.log4j.Logger;

/**
 * Entities whose data the server has not sent yet, or sent empty: 1.8.9 took both for errors.
 *
 * <ul>
 *   <li>a player spawned with no data at all: the packet's list is null, and asking for it went on
 *       to a data watcher the client's copy of the packet never has (NullPointerException, "Error
 *       executing task"). Here the list stays null, which the handler already accepts;
 *   <li>a dropped item in the ticks between its spawn and its data: the game draws stone in its
 *       place until the item arrives, and wrote an error line each time it was asked. The stone
 *       stays, the lines go.
 * </ul>
 *
 * {@code -Dsteinbridge.opt.vanillaLateData=true} brings back 1.8.9's behaviour.
 */
public final class LateData {

    private static final boolean VANILLA = NetFixOptions.VANILLA_LATE_DATA;

    private LateData() {}

    /** DataWatcher.getAllWatched() in S0CPacketSpawnPlayer's list. */
    public static Object watched(Object watcher) {
        return watcher == null && !VANILLA ? null : ((DataWatcher) watcher).getAllWatched();
    }

    /** Logger.error in EntityItem.getEntityItem. */
    public static void noItem(Object logger, Object message) {
        if (VANILLA) {
            ((Logger) logger).error((String) message);
        }
    }
}
