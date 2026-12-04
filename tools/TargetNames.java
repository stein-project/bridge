/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Readable names for the rewritten-targets table ({@link RewrittenTargets}): obfuscated 1.8.9 class
 * and method names to MCP's ("bfk.a(FZ)F" to "EntityRenderer.getFOVModifier"), from MCP's
 * joined.srg and methods.csv. A method the srg does not list under its call-site owner (inherited)
 * is looked up in the superclasses and interfaces of the game jar.
 */
final class TargetNames {

    /** Obfuscated class -> MCP internal name. */
    private final Map<String, String> classes = new HashMap<>();

    /** "owner name desc" (obfuscated) -> SRG method name (func_...). */
    private final Map<String, String> methods = new HashMap<>();

    /** SRG method name -> MCP name. */
    private final Map<String, String> mcp = new HashMap<>();

    /** Obfuscated class -> its superclass and interfaces (game jar). */
    private final Map<String, List<String>> supers;

    /**
     * @param srg the lines of joined.srg ("CL: obf mcp", "MD: obf/name desc mcp/func_x desc")
     * @param csv the lines of methods.csv ("searge,name,side,desc")
     * @param supers obfuscated class -> its direct supertypes (may be empty)
     */
    TargetNames(List<String> srg, List<String> csv, Map<String, List<String>> supers) {
        this.supers = supers;
        for (String line : srg) {
            String[] f = line.split(" ");
            if (line.startsWith("CL: ") && f.length >= 3) {
                classes.put(f[1], f[2]);
            } else if (line.startsWith("MD: ") && f.length >= 5) {
                int slash = f[1].lastIndexOf('/');
                String func = f[3].substring(f[3].lastIndexOf('/') + 1);
                methods.put(
                        f[1].substring(0, slash) + " " + f[1].substring(slash + 1) + " " + f[2],
                        func);
            }
        }
        for (String line : csv) {
            String[] f = line.split(",", 3);
            if (f.length >= 2 && f[0].startsWith("func_")) {
                mcp.put(f[0], f[1]);
            }
        }
    }

    /**
     * "EntityRenderer" for "bfk", "List" for "java/util/List", "GameSettings.Options" for "avh$a".
     */
    String simpleClass(String owner) {
        String full = classes.getOrDefault(owner, owner);
        return full.substring(full.lastIndexOf('/') + 1).replace('$', '.');
    }

    /**
     * "EntityRenderer.getFOVModifier"; the SRG name when MCP has none; the obfuscated name when the
     * srg does not know the method (a library class, a constructor).
     */
    String method(String owner, String name, String desc) {
        String func = find(owner, name, desc);
        String readable = func == null ? name : mcp.getOrDefault(func, func);
        return simpleClass(owner) + "." + readable;
    }

    /**
     * A method reference as the patcher writes scopes: "bfr.a(Lpk;Lbia;F)V", or "ave.a" for every
     * overload.
     */
    String scope(String scope) {
        int dot = scope.indexOf('.');
        int paren = scope.indexOf('(');
        String owner = scope.substring(0, dot);
        if (paren < 0) {
            return simpleClass(owner) + "." + scope.substring(dot + 1) + " (every overload)";
        }
        return method(owner, scope.substring(dot + 1, paren), scope.substring(paren));
    }

    private String find(String owner, String name, String desc) {
        List<String> todo = new ArrayList<>(List.of(owner));
        for (int i = 0; i < todo.size() && i < 64; i++) {
            String c = todo.get(i);
            String func = methods.get(c + " " + name + " " + desc);
            if (func != null) {
                return func;
            }
            todo.addAll(supers.getOrDefault(c, List.of()));
        }
        return null;
    }
}
