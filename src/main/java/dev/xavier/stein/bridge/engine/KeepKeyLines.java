/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.bridge.engine;

import java.util.HashSet;
import java.util.Set;

/**
 * The key lines of the old options.txt that a new save left out, so {@link OptionsWriter} can keep
 * them.
 *
 * <p>saveOptions writes only the keys registered at that moment. A mod registers its keys after
 * startGame, and a mod that is turned off or failed to load does not register them at all: a save
 * before the registration, or while the mod is off, dropped its {@code key_} lines, and the
 * player's keys went back to their defaults the next time the mod ran. Here those lines are carried
 * over untouched; a key that is registered is written by the game as always, so its line is never
 * doubled. Pure text, nothing of the game, so the build's SanityTest checks it.
 */
public final class KeepKeyLines {

    private static final String PREFIX = "key_";

    private KeepKeyLines() {}

    /**
     * The {@code key_<name>:<code>} lines of {@code old} whose name is not in {@code written}, each
     * followed by a line break, in their original order; empty when none is missing.
     */
    public static String missing(String written, String old) {
        if (old == null || old.isEmpty()) {
            return "";
        }
        Set<String> names = new HashSet<>();
        for (String line : written.split("\n", -1)) {
            String name = name(line);
            if (name != null) {
                names.add(name);
            }
        }
        StringBuilder out = new StringBuilder();
        for (String line : old.split("\n", -1)) {
            String name = name(line);
            if (name != null && names.add(name)) {
                out.append(strip(line)).append('\n');
            }
        }
        return out.toString();
    }

    /** The key's name of a {@code key_<name>:<code>} line, or null for any other line. */
    private static String name(String line) {
        String l = strip(line);
        if (!l.startsWith(PREFIX)) {
            return null;
        }
        int colon = l.lastIndexOf(':');
        if (colon <= PREFIX.length() || colon == l.length() - 1) {
            return null;
        }
        for (int i = colon + 1; i < l.length(); i++) {
            char c = l.charAt(i);
            if ((c < '0' || c > '9') && !(c == '-' && i == colon + 1)) {
                return null; // not a key code: left out rather than carried over damaged
            }
        }
        return l.substring(PREFIX.length(), colon);
    }

    private static String strip(String line) {
        return line.endsWith("\r") ? line.substring(0, line.length() - 1) : line;
    }
}
