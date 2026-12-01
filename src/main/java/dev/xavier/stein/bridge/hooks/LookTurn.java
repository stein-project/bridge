/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.bridge.hooks;

/**
 * The frame's mouse turn handed to {@link HookSink#mouseLook}: the listener changes the fields (or
 * sets {@link #cancelled}). One object, reused every frame (game thread).
 */
public final class LookTurn {

    /** The turn of the frame, in the game's units (EntityPlayerSP.setAngles). */
    public float yaw;

    public float pitch;

    /** The view does not turn this frame. */
    public boolean cancelled;
}
