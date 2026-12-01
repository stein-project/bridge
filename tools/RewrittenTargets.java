/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Build step of the Bridge: the table of game methods the Bridge rewrote, {@code
 * steinbridge/rewritten-targets.json} in the Bridge jar, which the Loader checks mods' mixins
 * against (a mixin aimed at one of them gets a clear message with the alternative instead of
 * failing in silence), plus the same table in Markdown for the SDK documentation.
 *
 * <p>Each entry: {@code owner}, {@code name}, {@code desc} (obfuscated 1.8.9, as the mixin's refmap
 * resolves them), {@code mcp} ("Class.method"), {@code kind}, {@code severity}, {@code use} (what
 * to do instead) and, for a call rewritten only inside some methods, {@code in} and {@code inMcp}
 * (those methods, as the patcher writes scopes: "bfr.a(Lpk;Lbia;F)V", or "ave.a" for every
 * overload).
 *
 * <p><b>How the entries come out of the rules</b> (only the rule files the game jar is patched
 * with: redirects-mc, -opt, -batch and -mods; the LWJGL renames, the mods-only matrix rules and the
 * sound library's are not about game methods):
 *
 * <ul>
 *   <li>{@code body} rule: kind {@code body}, severity {@code warn}. The method is still called
 *       everywhere, so an {@code @Inject} at HEAD or RETURN still runs; any other injection point,
 *       {@code @Redirect}, {@code @ModifyVariable} or {@code @ModifyConstant} inside it finds
 *       nothing (the body is one call to the Bridge), and an {@code @Overwrite} drops the Bridge's
 *       version.
 *   <li>call-site rule without a scope (rename, "solo", "static"): kind {@code redirect}. No game
 *       code calls the method any more, so a mixin INVOKE point on it ({@code @Redirect},
 *       {@code @WrapOperation}, {@code @Inject(at = INVOKE)}) never matches: always an error.
 *       Severity is about injecting into the method itself: {@code warn} when the Bridge's
 *       replacement still calls the original (found in the Bridge's call graph, or declared "keeps"
 *       in the hand-maintained list), {@code error} when nothing calls it any more.
 *   <li>call-site rule with a scope (also "new": an allocation): kind {@code redirect} with {@code
 *       in}, severity {@code error}, but only for INVOKE/NEW points on that call inside those
 *       methods. A mixin into the method itself, or into the containing method at other points, is
 *       not affected.
 *   <li>not entries: "before"/"after" hooks (the original call stays where it was), "field" (new
 *       fields), any rule on an {@code org/lwjgl} owner (every LWJGL call of the game is rewritten
 *       to LWJGL 3 by name already, and a mixin touching GL is unsupported under Stein GFX: the
 *       Loader treats an injection point on {@code org/lwjgl/} as unsupported as a whole) and array
 *       allocations.
 *   <li>hand-maintained list ({@code patcher/rewritten-targets.txt}): kind {@code gfx}, severity
 *       {@code error}, for the paths Stein GFX draws itself without calling the game's method
 *       (player pose, model parts, particles, name labels, terrain, retained block entities, cached
 *       text), with the declarative description to use; the "use" text per Bridge class or hook,
 *       which turns the rules' destinations into the events of the Stein Loader API; and "keeps".
 * </ul>
 *
 * One entry per method; when several apply, gfx wins over a global redirect, which wins over a
 * body, which wins over scoped redirects.
 *
 * <p>Usage: {@code RewrittenTargets <out.json> <out.md> <joined.srg> <methods.csv> <game.jar>
 * <bridge classes dir> <rewritten-targets.txt> <rules.tsv>...}
 */
public final class RewrittenTargets {

    /** In precedence order (the first wins). */
    enum Kind {
        GFX,
        REDIRECT,
        BODY;

        String id() {
            return name().toLowerCase();
        }
    }

    /** One patcher rule: class, name2, descriptor, name3, newOwner, mode, scope. */
    record Rule(
            String owner,
            String name,
            String desc,
            String name3,
            String newOwner,
            String mode,
            String scope) {}

    /** One table entry. */
    static final class Entry {
        final String owner;
        final String name;
        final String desc;
        Kind kind;

        /** Scoped redirect: the containing methods (empty: everywhere). */
        final Set<String> in = new TreeSet<>();

        /** The rules' destinations ("newOwner.name3"), for the "use" lookup. */
        final List<String> vias = new ArrayList<>();

        /** A global redirect whose replacement still calls the original. */
        boolean keeps;

        String use;

        Entry(String owner, String name, String desc, Kind kind) {
            this.owner = owner;
            this.name = name;
            this.desc = desc;
            this.kind = kind;
        }

        String key() {
            return owner + "." + name + desc;
        }

        String severity() {
            return kind == Kind.BODY || kind == Kind.REDIRECT && in.isEmpty() && keeps
                    ? "warn"
                    : "error";
        }
    }

    /** The hand-maintained list: gfx targets, "use" texts and "keeps". */
    static final class Extra {
        final Map<String, String> gfx = new LinkedHashMap<>();
        final Map<String, String> use = new HashMap<>();
        final Set<String> keeps = new TreeSet<>();
        final Set<String> drops = new TreeSet<>();

        static Extra parse(List<String> lines) {
            Extra x = new Extra();
            for (String line : lines) {
                if (line.isBlank() || line.startsWith("#")) {
                    continue;
                }
                String[] f = line.split("\t");
                switch (f[0]) {
                    case "gfx" -> x.gfx.put(f[1] + "." + f[2] + f[3], f[4]);
                    case "use" -> x.use.put(f[1], f[2]);
                    case "keeps" -> x.keeps.add(f[1] + "." + f[2] + f[3]);
                    case "drops" -> x.drops.add(f[1] + "." + f[2] + f[3]);
                    default -> throw new IllegalArgumentException("unknown line: " + line);
                }
            }
            return x;
        }
    }

    private RewrittenTargets() {}

    static List<Rule> parseRules(List<String> lines) {
        List<Rule> rules = new ArrayList<>();
        for (String line : lines) {
            if (line.isBlank() || line.trim().startsWith("#")) {
                continue;
            }
            String[] f = line.split("\t");
            if (f.length < 4) {
                continue;
            }
            String owner = f[0].trim();
            String newOwner = f.length > 4 && !f[4].isEmpty() ? f[4] : owner;
            String mode = f.length > 5 ? f[5].trim() : "";
            String scope = f.length > 6 && !f[6].isBlank() ? f[6].trim() : null;
            rules.add(new Rule(owner, f[1], f[2], f[3], newOwner, mode, scope));
        }
        return rules;
    }

    /**
     * The entries, before the "use" texts: rules (see the class comment), then the gfx list. {@code
     * reach} answers whether a global redirect's replacement still calls the original.
     */
    static Map<String, Entry> classify(List<Rule> rules, Extra extra, Reach reach) {
        // Per method: its body rule, its global rule and its scoped rules (by scope). As in the
        // patcher, a later rule with the same key and scope replaces the earlier one.
        Map<String, Rule> bodies = new LinkedHashMap<>();
        Map<String, Rule> globals = new LinkedHashMap<>();
        Map<String, Map<String, Rule>> scoped = new LinkedHashMap<>();
        for (Rule r : rules) {
            boolean body = r.mode.equals("body");
            if (!body && !Set.of("", "solo", "static", "new").contains(r.mode)
                    || r.owner.startsWith("org/lwjgl/")
                    || r.owner.startsWith("[")) {
                continue;
            }
            String key = r.owner + "." + r.name + r.desc;
            if (body) {
                bodies.put(key, r);
            } else if (r.scope == null) {
                globals.put(key, r);
            } else {
                scoped.computeIfAbsent(key, k -> new LinkedHashMap<>()).put(r.scope, r);
            }
        }
        Map<String, Entry> out = new LinkedHashMap<>();
        for (Map.Entry<String, Rule> g : globals.entrySet()) {
            Rule r = g.getValue();
            Entry e = new Entry(r.owner, r.name, r.desc, Kind.REDIRECT);
            e.vias.add(r.newOwner + "." + r.name3);
            e.keeps =
                    extra.keeps.contains(e.key())
                            || !extra.drops.contains(e.key())
                                    && reach.reaches(r.newOwner, r.name3, r.owner, r.name, r.desc);
            out.put(g.getKey(), e);
        }
        for (Map.Entry<String, Rule> b : bodies.entrySet()) {
            Rule r = b.getValue();
            Entry e = new Entry(r.owner, r.name, r.desc, Kind.BODY);
            e.vias.add(r.newOwner + "." + r.name3);
            out.putIfAbsent(b.getKey(), e);
        }
        for (Map.Entry<String, Map<String, Rule>> s : scoped.entrySet()) {
            if (out.containsKey(s.getKey())) {
                continue; // the global rule or the body covers it
            }
            Rule r = s.getValue().values().iterator().next();
            Entry e = new Entry(r.owner, r.name, r.desc, Kind.REDIRECT);
            for (Rule x : s.getValue().values()) {
                e.vias.add(x.newOwner + "." + x.name3);
            }
            e.in.addAll(s.getValue().keySet());
            out.put(s.getKey(), e);
        }
        for (Map.Entry<String, String> g : extra.gfx.entrySet()) {
            String k = g.getKey();
            int dot = k.indexOf('.');
            int paren = k.indexOf('(');
            Entry e =
                    out.computeIfAbsent(
                            k,
                            x ->
                                    new Entry(
                                            k.substring(0, dot),
                                            k.substring(dot + 1, paren),
                                            k.substring(paren),
                                            Kind.GFX));
            e.kind = Kind.GFX;
            e.in.clear();
            e.use = g.getValue();
        }
        for (Entry e : out.values()) {
            if (e.use == null) {
                e.use = use(e, extra);
            }
        }
        return out;
    }

    /** The alternative: the hand list's text for the hook or the Bridge class, or a default. */
    private static String use(Entry e, Extra extra) {
        for (String via : e.vias) {
            String exact = extra.use.get(via);
            if (exact != null) {
                return exact;
            }
        }
        for (String via : e.vias) {
            String byClass = extra.use.get(via.substring(0, via.lastIndexOf('.')));
            if (byClass != null) {
                return byClass;
            }
        }
        return switch (e.kind) {
            case BODY ->
                    "Inject at HEAD or RETURN only: the rest of the body is the Bridge's own"
                            + " version.";
            case REDIRECT ->
                    !e.in.isEmpty()
                            ? "Inject into the containing method at HEAD/RETURN or at another"
                                    + " point: this call inside it goes through the Bridge."
                            : e.keeps
                                    ? "Inject into this method itself, not at its call sites:"
                                            + " every caller reaches it through the Bridge."
                                    : "Inject into the calling methods instead: no game code"
                                            + " calls this method any more.";
            case GFX -> "Use the Stein Loader API's draw descriptions.";
        };
    }

    /** Whether a replacement still calls the original (see {@link TargetReach}). */
    interface Reach {
        boolean reaches(
                String startOwner, String startName, String owner, String name, String desc);
    }

    // ---- output ----

    static List<Entry> sorted(Map<String, Entry> entries, TargetNames names) {
        List<Entry> list = new ArrayList<>(entries.values());
        list.sort(
                Comparator.comparing((Entry e) -> e.kind)
                        .thenComparing(e -> !e.in.isEmpty())
                        .thenComparing(e -> names.method(e.owner, e.name, e.desc))
                        .thenComparing(Entry::key));
        return list;
    }

    static String json(List<Entry> entries, TargetNames names) {
        StringBuilder b = new StringBuilder("[\n");
        for (int i = 0; i < entries.size(); i++) {
            Entry e = entries.get(i);
            b.append("  {");
            field(b, "owner", e.owner).append(", ");
            field(b, "name", e.name).append(", ");
            field(b, "desc", e.desc).append(", ");
            field(b, "mcp", names.method(e.owner, e.name, e.desc)).append(", ");
            field(b, "kind", e.kind.id()).append(", ");
            field(b, "severity", e.severity()).append(", ");
            field(b, "use", e.use);
            if (!e.in.isEmpty()) {
                b.append(", ");
                array(b, "in", new ArrayList<>(e.in)).append(", ");
                array(b, "inMcp", e.in.stream().map(names::scope).toList());
            }
            b.append(i + 1 < entries.size() ? "},\n" : "}\n");
        }
        return b.append("]\n").toString();
    }

    private static StringBuilder field(StringBuilder b, String key, String value) {
        return b.append(quote(key)).append(": ").append(quote(value));
    }

    private static StringBuilder array(StringBuilder b, String key, List<String> values) {
        b.append(quote(key)).append(": [");
        for (int i = 0; i < values.size(); i++) {
            b.append(i > 0 ? ", " : "").append(quote(values.get(i)));
        }
        return b.append("]");
    }

    static String quote(String s) {
        StringBuilder b = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"' -> b.append("\\\"");
                case '\\' -> b.append("\\\\");
                case '\n' -> b.append("\\n");
                case '\t' -> b.append("\\t");
                default -> {
                    if (c < 0x20) {
                        b.append(String.format("\\u%04x", (int) c));
                    } else {
                        b.append(c);
                    }
                }
            }
        }
        return b.append('"').toString();
    }

    static String markdown(List<Entry> entries, TargetNames names) {
        StringBuilder b = new StringBuilder();
        b.append("# Game methods the Stein Bridge rewrites\n\n")
                .append("Generated by the Bridge build (`tools/RewrittenTargets.java`) from the")
                .append(
                        " patcher rules and `patcher/rewritten-targets.txt`; the same table travels")
                .append(" in the Bridge jar as `steinbridge/rewritten-targets.json`, and the Stein")
                .append(" Loader checks every mixin against it. Do not edit by hand.\n\n")
                .append("The Bridge adapts the game when it is installed, and mixins apply on top")
                .append(" of the adapted game. Where the Bridge changed a method, a mixin written")
                .append(" against the vanilla code may not find what it looks for:\n\n")
                .append("- **gfx**: Stein GFX draws this itself and the method no longer runs")
                .append(" (in the cases described). Use the declarative description named in the")
                .append(" table. Severity: error.\n")
                .append("- **redirect**: every call to this method (or, with *only in*, the call")
                .append(" inside those methods) goes to the Bridge. `@Redirect`, `@WrapOperation`")
                .append(" and `@Inject(at = @At(value = \"INVOKE\"))` on that call never match")
                .append(" (error). Injecting into the method itself: *warn* when the Bridge still")
                .append(" calls the original, *error* when nothing calls it any more.\n")
                .append("- **body**: the Bridge replaced the method's body. `@Inject` at HEAD or")
                .append(" RETURN still runs; other injection points, `@ModifyVariable` and")
                .append(" `@ModifyConstant` find nothing, and `@Overwrite` drops the Bridge's")
                .append(" version. Severity: warn.\n\n")
                .append("Calls into LWJGL (`org/lwjgl/...`) are all rewritten and are not listed:")
                .append(" a mixin must not target them (draw with the Stein API instead).\n");
        Map<Kind, String> titles = new EnumMap<>(Kind.class);
        titles.put(Kind.GFX, "Drawn by Stein GFX");
        titles.put(Kind.REDIRECT, "Redirected calls");
        titles.put(Kind.BODY, "Replaced bodies");
        for (Kind k : Kind.values()) {
            List<Entry> of = entries.stream().filter(e -> e.kind == k).toList();
            b.append("\n## ").append(titles.get(k)).append(" (").append(of.size()).append(")\n\n");
            b.append("| Method (MCP) | Obfuscated | Severity | Only in | Use instead |\n");
            b.append("|---|---|---|---|---|\n");
            for (Entry e : of) {
                b.append("| `")
                        .append(names.method(e.owner, e.name, e.desc))
                        .append("` | `")
                        .append(e.key())
                        .append("` | ")
                        .append(e.severity())
                        .append(" | ")
                        .append(
                                String.join(
                                        "<br>",
                                        e.in.stream()
                                                .map(s -> "`" + names.scope(s) + "`")
                                                .toList()))
                        .append(" | ")
                        .append(e.use.replace("|", "\\|"))
                        .append(" |\n");
            }
        }
        return b.toString();
    }

    // ---- the build step ----

    public static void main(String[] args) throws IOException {
        if (args.length < 8) {
            System.err.println(
                    "usage: RewrittenTargets <out.json> <out.md> <joined.srg> <methods.csv>"
                            + " <game.jar> <bridge classes dir> <rewritten-targets.txt>"
                            + " <rules.tsv>...");
            System.exit(2);
        }
        Map<String, List<String>> supers = new HashMap<>();
        Set<String> gameMethods = new HashSet<>();
        try (ZipFile jar = new ZipFile(args[4])) {
            for (ZipEntry z : jar.stream().toList()) {
                if (z.getName().endsWith(".class")) {
                    try (InputStream in = jar.getInputStream(z)) {
                        ClassReader r = new ClassReader(in);
                        List<String> s = new ArrayList<>();
                        if (r.getSuperName() != null) {
                            s.add(r.getSuperName());
                        }
                        s.addAll(List.of(r.getInterfaces()));
                        supers.put(r.getClassName(), s);
                        r.accept(
                                new ClassVisitor(Opcodes.ASM9) {
                                    @Override
                                    public MethodVisitor visitMethod(
                                            int a, String n, String d, String sig, String[] e) {
                                        gameMethods.add(r.getClassName() + "." + n + d);
                                        return null;
                                    }
                                },
                                ClassReader.SKIP_CODE);
                    }
                }
            }
        }
        List<byte[]> bridge = new ArrayList<>();
        try (Stream<Path> files = Files.walk(Path.of(args[5]))) {
            for (Path f : files.filter(p -> p.toString().endsWith(".class")).toList()) {
                bridge.add(Files.readAllBytes(f));
            }
        }
        TargetReach reach = new TargetReach(bridge, supers);
        TargetNames names = new TargetNames(read(Path.of(args[2])), read(Path.of(args[3])), supers);
        Extra extra = Extra.parse(read(Path.of(args[6])));
        List<Rule> rules = new ArrayList<>();
        for (int i = 7; i < args.length; i++) {
            rules.addAll(parseRules(read(Path.of(args[i]))));
        }
        Map<String, Entry> entries = classify(rules, extra, reach::reaches);
        check(extra, rules, gameMethods);
        for (String k : union(extra.keeps, extra.drops)) {
            Entry e = entries.get(k);
            if (e == null || e.kind != Kind.REDIRECT || !e.in.isEmpty()) {
                throw new IllegalStateException("keeps/drops names no global redirect: " + k);
            }
        }
        List<Entry> list = sorted(entries, names);
        write(Path.of(args[0]), json(list, names));
        write(Path.of(args[1]), markdown(list, names));
        System.out.println(summary(list));
    }

    /**
     * "rewritten targets: 12 gfx, 40 redirect (25 global, 15 scoped), 46 body; 30 error, 52 warn".
     */
    static String summary(List<Entry> list) {
        long gfx = list.stream().filter(e -> e.kind == Kind.GFX).count();
        long global = list.stream().filter(e -> e.kind == Kind.REDIRECT && e.in.isEmpty()).count();
        long scoped = list.stream().filter(e -> e.kind == Kind.REDIRECT && !e.in.isEmpty()).count();
        long body = list.stream().filter(e -> e.kind == Kind.BODY).count();
        long warn = list.stream().filter(e -> e.severity().equals("warn")).count();
        return "rewritten targets: "
                + gfx
                + " gfx, "
                + (global + scoped)
                + " redirect ("
                + global
                + " global, "
                + scoped
                + " only inside some methods), "
                + body
                + " body; "
                + (list.size() - warn)
                + " error, "
                + warn
                + " warn";
    }

    /** The hand list must name real game methods and Bridge destinations the rules use. */
    private static void check(Extra extra, List<Rule> rules, Set<String> gameMethods) {
        for (String k : extra.gfx.keySet()) {
            if (!gameMethods.contains(k)) {
                throw new IllegalStateException("gfx names no method of the game: " + k);
            }
        }
        Set<String> vias = new HashSet<>();
        for (Rule r : rules) {
            vias.add(r.newOwner);
            vias.add(r.newOwner + "." + r.name3);
        }
        for (String k : extra.use.keySet()) {
            if (!vias.contains(k)) {
                throw new IllegalStateException("use names no destination of the rules: " + k);
            }
        }
    }

    private static Set<String> union(Set<String> a, Set<String> b) {
        Set<String> u = new TreeSet<>(a);
        u.addAll(b);
        return u;
    }

    private static List<String> read(Path p) throws IOException {
        return Files.readAllLines(p, StandardCharsets.UTF_8);
    }

    private static void write(Path p, String s) throws IOException {
        Files.createDirectories(p.getParent());
        Files.writeString(p, s, StandardCharsets.UTF_8);
    }
}
