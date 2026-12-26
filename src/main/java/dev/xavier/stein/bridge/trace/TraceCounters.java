/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.bridge.trace;

/**
 * What the renderer created during the session, counted where it happens: a hitch line ({@link
 * Hitches}) says how many were created while the frame was stuck. Creating a pipeline (a shader
 * variant seen for the first time) or a texture can take the game thread long enough to be seen.
 * Plain counters: written on the game thread, read by the watch, an off-by-one is harmless.
 */
public final class TraceCounters {

    private static volatile long pipelines;
    private static volatile long textures;

    private TraceCounters() {}

    /** A graphics pipeline was created (SteinPipelineCache, on a miss). */
    public static void pipeline() {
        pipelines++;
    }

    /** A texture was created on the GPU. */
    public static void texture() {
        textures++;
    }

    static long pipelines() {
        return pipelines;
    }

    static long textures() {
        return textures;
    }
}
