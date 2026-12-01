/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.bridge.launch;

/**
 * Game entry point into SteinBridge: checks the Java version before loading anything from the game
 * or from SteinBridge, then starts the game, through the Stein Loader's class loader when the
 * Loader is installed (it applies the mods' mixins before the game's classes load).
 *
 * <p>Deliberately compiled with {@code --release 8} (the rest of SteinBridge is Java 25): when
 * opened by a launcher or profile with an old Java, this class still loads and explains what is
 * missing, instead of the game crashing with UnsupportedClassVersionError on the first class of
 * ours. It only uses the Java 8 API.
 */
public final class Main {

    /** Minimum version: the bridge (LWJGL 3, FFM, the engine) is written for Java 25. */
    static final int REQUIRED = 25;

    /**
     * The game's arguments as this process got them: the benchmark reopens the game with them in
     * another graphics mode. Kept here, not in a system property, because they hold the session's
     * access token and the benchmark's report lists the Stein properties.
     */
    public static volatile String[] arguments = new String[0];

    private Main() {}

    public static void main(String[] args) throws Throwable {
        arguments = args.clone();
        String spec = System.getProperty("java.specification.version", "0");
        int feature = feature(spec);
        if (feature < REQUIRED) {
            refuse(feature);
            return;
        }
        // With the Stein Loader on the class path, the game runs in the Loader's class loader,
        // which
        // applies the mods' mixins (D8); the Bridge alone runs the game in this one.
        Class<?> launch = loaderLaunch();
        ClassLoader game = Main.class.getClassLoader();
        if (launch != null) {
            try {
                game =
                        (ClassLoader)
                                launch.getMethod("classLoader", String[].class)
                                        .invoke(null, (Object) args);
            } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                System.err.println(
                        "[steinbridge] the Loader's launch failed, starting without it: " + e);
                launch = null;
            }
        }
        Thread.currentThread().setContextClassLoader(game);
        // Before the game's first log line: no ${...} lookups from what the server sends.
        // The session log first: the copy of the output has to be in place before the game's log
        // system takes System.out for its console.
        try {
            Class.forName("dev.xavier.stein.bridge.core.SessionLog", true, game)
                    .getMethod("start", String[].class)
                    .invoke(null, (Object) args);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            System.err.println("[log] the session log is off: " + e);
        }
        Class.forName("dev.xavier.stein.bridge.core.LogLookups", true, game)
                .getMethod("install")
                .invoke(null);
        if (launch != null) {
            // The mods and their mixins, before the first game class loads. Whatever fails there,
            // the game still starts (without the mods' mixins).
            try {
                launch.getMethod("beforeGame", String[].class).invoke(null, (Object) args);
            } catch (Throwable e) {
                Throwable cause =
                        e instanceof java.lang.reflect.InvocationTargetException
                                        && e.getCause() != null
                                ? e.getCause()
                                : e;
                System.err.println(
                        "[steinbridge] the mods' launch failed, starting without their mixins: "
                                + cause);
                cause.printStackTrace();
            }
        }
        Class<?> mc = Class.forName("net.minecraft.client.main.Main", true, game);
        java.lang.reflect.Method main = mc.getMethod("main", String[].class);
        try {
            main.invoke(null, (Object) args);
        } catch (java.lang.reflect.InvocationTargetException e) {
            throw e.getCause();
        }
    }

    /** The Stein Loader's launch, when the Loader is on the class path; otherwise null. */
    private static Class<?> loaderLaunch() {
        try {
            return Class.forName("dev.xavier.stein.loader.launch.Launch");
        } catch (ClassNotFoundException | LinkageError e) {
            return null;
        }
    }

    /** "1.8" -> 8; "25" -> 25; unreadable -> 0. */
    static int feature(String spec) {
        try {
            String s = spec.startsWith("1.") ? spec.substring(2) : spec;
            int dot = s.indexOf('.');
            return Integer.parseInt(dot < 0 ? s : s.substring(0, dot));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static void refuse(int feature) {
        // Runs before the game: no game classes, no language files. A small table chosen by the
        // system language (pt -> Portuguese, es -> Spanish, anything else -> English).
        String lang = java.util.Locale.getDefault().getLanguage();
        String[] t;
        if ("pt".equals(lang)) {
            t =
                    new String[] {
                        "O SteinBridge precisa do Java ",
                        "Este e o Java ",
                        ", em:\n",
                        "Abra pelo perfil \"SteinBridge 1.8.9\" criado pelo instalador (ele usa o"
                                + " Java 25 que o instalador trouxe) ou aponte o Java do perfil para um"
                                + " Java 25."
                    };
        } else if ("es".equals(lang)) {
            t =
                    new String[] {
                        "SteinBridge necesita Java ",
                        "Este es Java ",
                        ", en:\n",
                        "Abre el juego con el perfil \"SteinBridge 1.8.9\" creado por el instalador"
                                + " (usa el Java 25 que trajo el instalador) o apunta el Java del"
                                + " perfil a un Java 25."
                    };
        } else {
            t =
                    new String[] {
                        "SteinBridge needs Java ",
                        "This is Java ",
                        ", at:\n",
                        "Launch from the \"SteinBridge 1.8.9\" profile created by the installer (it"
                                + " uses the Java 25 the installer brought) or point the profile's Java"
                                + " to a Java 25."
                    };
        }
        String msg =
                t[0]
                        + REQUIRED
                        + ".\n\n"
                        + t[1]
                        + (feature > 0 ? String.valueOf(feature) : "?")
                        + t[2]
                        + System.getProperty("java.home")
                        + "\n\n"
                        + t[3];
        System.err.println("[steinbridge] " + msg.replace('\n', ' '));
        try {
            if (!java.awt.GraphicsEnvironment.isHeadless()) {
                javax.swing.JOptionPane.showMessageDialog(
                        null, msg, "SteinBridge", javax.swing.JOptionPane.ERROR_MESSAGE);
            }
        } catch (Throwable ignored) {
            // no graphical interface: the message already went to the log
        }
        System.exit(1);
    }
}
