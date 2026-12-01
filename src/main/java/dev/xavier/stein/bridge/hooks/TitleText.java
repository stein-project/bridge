/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.bridge.hooks;

/**
 * A title packet handed to {@link HookSink#titleReceived}: the texts (formatted, null where the
 * packet does not set one) and the times in ticks (-1: unchanged or reset). One object, reused
 * (game thread).
 */
public final class TitleText {

    public String title;
    public String subtitle;
    public int fadeIn;
    public int stay;
    public int fadeOut;
}
