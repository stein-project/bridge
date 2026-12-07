/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.bridge.engine;

/**
 * Whether the calling thread is the integrated server's ("Server thread"), for the versions the
 * client's caches follow.
 *
 * <p>In singleplayer the server's world shares the game's code: its block and light writes went
 * through the same hooks as the client's and raised the versions of the client's light caches,
 * which then missed on almost every frame although the client's chunks had not changed (the server
 * keeps its own copy of every chunk). Its writes are now left out; any other thread still counts.
 */
final class ServerThread {

    private static volatile Thread server;

    private ServerThread() {}

    /** True on the integrated server's thread (remembered by name the first time it is seen). */
    static boolean current() {
        Thread t = Thread.currentThread();
        Thread s = server;
        if (t == s) {
            return true;
        }
        if ("Server thread".equals(t.getName())) {
            server = t; // a new world starts a new server thread
            return true;
        }
        return false;
    }
}
