/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.bridge.trace;

import java.util.regex.Pattern;

/**
 * Takes out of a text what identifies the player before it is written to a log or a report that
 * goes to someone else: the Windows (or Linux) user name in paths, e-mails, and access tokens. A
 * report is sent in a public channel; a path like {@code C:\Users\<name>\} or a token in it would
 * travel with it.
 */
public final class Redact {

    private static final Pattern EMAIL =
            Pattern.compile("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}");

    /** JWT-like tokens (three base64url parts) and long opaque ones after a token-ish key. */
    private static final Pattern JWT =
            Pattern.compile("eyJ[A-Za-z0-9_-]{8,}\\.[A-Za-z0-9_-]{8,}\\.[A-Za-z0-9_-]{8,}");

    private static final Pattern TOKEN_ARG =
            Pattern.compile(
                    "(?i)(--accessToken|accessToken|token:|session id is token:)(\\s*[=:]?\\s*)"
                            + "([A-Za-z0-9._-]{16,})");

    private static final Pattern WIN_USER =
            Pattern.compile("(?i)([A-Z]:[\\\\/]Users[\\\\/])([^\\\\/\\s\"']+)");

    private static final Pattern UNIX_USER = Pattern.compile("(/home/|/Users/)([^/\\s\"']+)");

    private Redact() {}

    public static String text(String s) {
        if (s == null || s.isEmpty()) {
            return s;
        }
        String out = JWT.matcher(s).replaceAll("<token>");
        out = TOKEN_ARG.matcher(out).replaceAll("$1$2<token>");
        out = EMAIL.matcher(out).replaceAll("<e-mail>");
        out = WIN_USER.matcher(out).replaceAll("$1<user>");
        out = UNIX_USER.matcher(out).replaceAll("$1<user>");
        String name = System.getProperty("user.name", "");
        if (name.length() >= 3) {
            out = out.replace(name, "<user>");
        }
        return out;
    }
}
