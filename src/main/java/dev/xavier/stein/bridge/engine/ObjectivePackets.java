/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.bridge.engine;

import net.minecraft.scoreboard.IScoreObjectiveCriteria;
import net.minecraft.scoreboard.ScoreObjective;
import net.minecraft.scoreboard.Scoreboard;

/**
 * Fixes in the client's handling of the scoreboard objective packet (S3BPacketScoreboardObjective,
 * NetHandlerPlayClient.handleScoreboardObjective), the sibling of {@link TeamPackets}.
 *
 * <p>1.8.9 trusts the server's order here too: creating an objective that already exists threw
 * IllegalArgumentException, and removing or renaming one that does not exist threw a
 * NullPointerException, each ending in "Error executing task" when a player changes servers behind
 * a proxy. Here the first is applied as an update of the existing objective (its scores stay), and
 * the others get an objective that is not on the scoreboard, so the packet changes nothing.
 *
 * <p>{@code -Dsteinbridge.opt.vanillaObjectives=true} brings back 1.8.9's behaviour. Only the
 * client's scoreboard is touched: nothing is sent to the server.
 */
public final class ObjectivePackets {

    private static final boolean VANILLA = NetFixOptions.VANILLA_OBJECTIVES;

    private static final RepeatLog LOG = new RepeatLog("teams", 10);

    private ObjectivePackets() {}

    /** Scoreboard.addScoreObjective(name, criteria) (action 0, create). */
    public static Object create(Object scoreboard, Object name, Object criteria) {
        Scoreboard board = (Scoreboard) scoreboard;
        String objective = (String) name;
        if (!VANILLA) {
            ScoreObjective existing = board.getObjective(objective);
            if (existing != null) {
                LOG.note("objective " + objective + " created again by the server: updated");
                return existing;
            }
        }
        return board.addScoreObjective(objective, (IScoreObjectiveCriteria) criteria);
    }

    /** Scoreboard.getObjective(name) (the other actions). */
    public static Object objective(Object scoreboard, Object name) {
        Scoreboard board = (Scoreboard) scoreboard;
        String objective = (String) name;
        ScoreObjective found = board.getObjective(objective);
        if (found != null || VANILLA) {
            return found;
        }
        LOG.note("packet for objective " + objective + ", which does not exist: ignored");
        return new ScoreObjective(board, objective, IScoreObjectiveCriteria.DUMMY);
    }
}
