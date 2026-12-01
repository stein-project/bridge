/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.gfx;

import dev.xavier.stein.bridge.core.CoreOptions;
import dev.xavier.stein.bridge.core.Log;

import net.minecraft.client.Minecraft;

import org.lwjgl.system.Platform;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * The message a player gets when the computer runs neither of Stein GFX's backends (Vulkan 1.2 or
 * OpenGL 4.1 core), and the clean exit after it: there is no other renderer to fall back to.
 *
 * <p>It runs while the window is being created, before the game's resources exist, so the text is
 * read straight from the Bridge's language files in the jar, in the language of the game's options
 * (English when the key is missing there). The dialog is a plain system one: Swing on Windows and
 * Linux, the system's own dialog on macOS (where Swing on the first thread, which GLFW holds, can
 * hang). The test bench's background mode only logs it.
 */
public final class SteinNoGraphics {

    private static final String LANG = "assets/steinlens/lang/";
    private static final String TITLE = "steinlens.graphicsApi.none.title";
    private static final String TEXT = "steinlens.graphicsApi.none";

    private SteinNoGraphics() {}

    /**
     * Tells the player and ends the process. {@code detail} (English, what each backend said) goes
     * to the log and under the message.
     */
    public static void exit(String detail) {
        Log.warn("gfx", "no Vulkan 1.2 nor OpenGL 4.1 core: " + detail);
        Map<String, String> lang = load(language());
        String title = lang.getOrDefault(TITLE, "Stein");
        String text = lang.getOrDefault(TEXT, "") + "\n\n" + detail;
        Log.warn("gfx", title + ": " + text.replace('\n', ' '));
        if (!CoreOptions.DIAG_BACKGROUND) {
            show(title, text);
        }
        System.exit(1);
    }

    private static String language() {
        try {
            Minecraft mc = Minecraft.getMinecraft();
            if (mc != null && mc.gameSettings != null && mc.gameSettings.language != null) {
                return mc.gameSettings.language;
            }
        } catch (RuntimeException | LinkageError e) {
            // before the game exists: English
        }
        return "en_US";
    }

    /** The English file, with the player's language on top. */
    private static Map<String, String> load(String language) {
        Map<String, String> map = new HashMap<>();
        read("en_US", map);
        if (!"en_US".equals(language)) {
            read(language, map);
        }
        return map;
    }

    private static void read(String language, Map<String, String> into) {
        InputStream in =
                SteinNoGraphics.class
                        .getClassLoader()
                        .getResourceAsStream(LANG + language + ".lang");
        if (in == null) {
            return;
        }
        try (BufferedReader r =
                new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            for (String line = r.readLine(); line != null; line = r.readLine()) {
                int eq = line.indexOf('=');
                if (eq > 0 && line.startsWith("steinlens.graphicsApi.none")) {
                    into.put(line.substring(0, eq), line.substring(eq + 1));
                }
            }
        } catch (IOException e) {
            Log.warn("gfx", "could not read the " + language + " language file: " + e);
        }
    }

    private static void show(String title, String text) {
        try {
            if (Platform.get() == Platform.MACOSX) {
                new ProcessBuilder(
                                "osascript",
                                "-e",
                                "on run argv",
                                "-e",
                                "display alert (item 1 of argv) message (item 2 of argv) as"
                                        + " critical",
                                "-e",
                                "end run",
                                title,
                                text)
                        .inheritIO()
                        .start()
                        .waitFor();
            } else if (!java.awt.GraphicsEnvironment.isHeadless()) {
                javax.swing.JOptionPane.showMessageDialog(
                        null, text, title, javax.swing.JOptionPane.ERROR_MESSAGE);
            }
        } catch (IOException | RuntimeException | LinkageError e) {
            Log.warn("gfx", "could not show the message: " + e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
