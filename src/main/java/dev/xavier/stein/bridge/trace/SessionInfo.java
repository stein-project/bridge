/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.bridge.trace;

import dev.xavier.stein.bridge.core.Log;
import dev.xavier.stein.gfx.SteinGfxOptions;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.world.World;

import org.lwjgl.opengl.Display;

import java.lang.management.ManagementFactory;

/**
 * What a problem report needs to know about the session, in the session log: once the game has
 * started, the window, the monitor, the frame limit, the graphics API, the render distance and the
 * Java arguments (without the player's user name); and, while it runs, each world or server joined
 * and left. A freeze at 1000 fps on a 240 Hz monitor in fullscreen is a different problem from one
 * at 60 fps in a window, and the log did not say which.
 */
public final class SessionInfo {

    private static World world;
    private static String place = "";

    private SessionInfo() {}

    /** After Minecraft.startGame (GameHooks.afterStartGame). */
    public static void started() {
        try {
            Minecraft mc = Minecraft.getMinecraft();
            GameSettings s = mc.gameSettings;
            Log.info(
                    "session",
                    "window "
                            + Display.getWidth()
                            + "x"
                            + Display.getHeight()
                            + (mc.isFullScreen() ? " fullscreen" : " windowed")
                            + ", monitor "
                            + Display.monitorHz()
                            + " Hz, frame limit "
                            + (s.limitFramerate
                                            >= GameSettings.Options.FRAMERATE_LIMIT.getValueMax()
                                    ? "none"
                                    : String.valueOf(s.limitFramerate))
                            + (s.enableVsync ? ", vsync on" : ", vsync off")
                            + ", "
                            + (SteinGfxOptions.VULKAN ? "Vulkan" : "OpenGL")
                            + ", render distance "
                            + s.renderDistanceChunks
                            + ", GUI scale "
                            + s.guiScale
                            + ", language "
                            + s.language);
            Log.info(
                    "session",
                    "java arguments: "
                            + Redact.text(
                                    String.join(
                                            " ",
                                            ManagementFactory.getRuntimeMXBean()
                                                    .getInputArguments())));
        } catch (Throwable e) {
            Log.info("session", "no session summary: " + e);
        }
    }

    /** Once a second (the watchdog's thread): a world or server joined or left. */
    public static void poll() {
        Minecraft mc = Minecraft.getMinecraft();
        World w = mc.theWorld;
        if (w == world) {
            return;
        }
        world = w;
        String now;
        if (w == null) {
            now = "";
        } else if (mc.isSingleplayer()) {
            now = "singleplayer";
        } else {
            ServerData d = mc.getCurrentServerData();
            now = "server " + (d != null ? d.serverIP : "(unknown address)");
        }
        if (now.equals(place)) {
            return; // a dimension change: same place
        }
        Log.info("session", now.isEmpty() ? "left " + place : "joined " + now);
        place = now;
    }
}
