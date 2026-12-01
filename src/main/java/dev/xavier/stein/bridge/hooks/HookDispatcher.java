/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.bridge.hooks;

/**
 * A listener that dispatches every hook itself, the Bridge's own listeners included (the Stein
 * Loader's event dispatcher).
 *
 * <p>When one is on the classpath and accepts, it becomes the only listener the hooks call, and the
 * Bridge's own listeners (the Lens) are handed to it: it calls them through the same dispatcher as
 * the mods, at a fixed priority, so the order between a mod and the Lens is defined instead of
 * depending on the classpath. Without one (the Bridge alone), the Bridge calls its listeners
 * directly ({@link Sinks}).
 */
public interface HookDispatcher extends HookSink {

    /**
     * Takes over the other listeners found on the classpath. Called once, from the hooks' static
     * initialization, before any hook.
     *
     * @param others the other listeners, in classpath order
     * @return false to decline (the Bridge then calls every listener directly, this one included)
     */
    boolean adopt(HookSink[] others);
}
