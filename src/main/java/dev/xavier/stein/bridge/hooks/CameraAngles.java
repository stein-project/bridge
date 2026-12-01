/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.bridge.hooks;

/**
 * The camera's angles for a frame, handed to {@link HookSink#cameraSetup}: they start at the view
 * entity's own, and the difference the listener leaves is applied to the view only. One object,
 * reused (game thread).
 */
public final class CameraAngles {

    public float yaw;
    public float pitch;
    public float roll;
    public float partialTicks;
}
