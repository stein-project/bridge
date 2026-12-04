/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import java.util.List;
import java.util.Map;

/**
 * The rewritten-targets table's generator ({@code tools/RewrittenTargets.java}): how patcher rules
 * become entries, kinds and severities, the hand list's overrides, the readable names and the
 * Bridge call graph, on small made-up inputs (no game jar needed).
 */
public final class RewrittenTargetsTest {

    private static int failures;

    private RewrittenTargetsTest() {}

    public static void main(String[] args) {
        parsing();
        kinds();
        overrides();
        names();
        reach();
        output();
        System.out.println(failures == 0 ? "ALL TESTS PASSED" : failures + " FAILURE(S)");
        System.exit(failures == 0 ? 0 : 1);
    }

    private static final String HOOKS = "dev/xavier/stein/bridge/hooks/GameHooks";

    private static final List<String> RULES =
            List.of(
                    "# a comment",
                    "",
                    "short\tline",
                    // body
                    "ns\ta\t(F)F\tsin\tdev/xavier/stein/bridge/engine/AngleTable\tbody",
                    // global, the replacement calls the original
                    "bfk\ta\t(FZ)F\tfov\t" + HOOKS + "\tstatic",
                    // global, nothing calls the original any more
                    "bfl\tE\t()V\tpushMatrix\tdev/xavier/stein/bridge/engine/GLMatrix",
                    // scoped twice, and the same scope again (a later rule replaces it)
                    "pr\tax\t()Z\tghostInvisible\t" + HOOKS + "\tstatic\tbjl.a(Lpr;FFFFFF)V",
                    "pr\tax\t()Z\tother\t" + HOOKS + "\tstatic\tbiv.b(Lpk;DDDFF)V",
                    "pr\tax\t()Z\tghostInvisible\t" + HOOKS + "\tstatic\tbjl.a(Lpr;FFFFFF)V",
                    // scoped, then global: the global covers it
                    "bfx\tb\t()V\tdraw\tdev/xavier/stein/bridge/engine/CloudCache\tstatic\tbfr.c(FI)V",
                    "bfx\tb\t()V\tdraw\tdev/xavier/stein/gfx/SteinTessCapture\tstatic",
                    // body and a scoped call of the same method: the body wins
                    "avt\ta\t(Leu;IIZ)V\tsetChatLine\tdev/xavier/stein/bridge/engine/ChatLines\tbody",
                    "avt\ta\t(Leu;IIZ)V\tx\tdev/xavier/stein/bridge/engine/Y\tstatic\tavt.a(Leu;I)V",
                    // a scoped allocation
                    "cj\t<init>\t(III)V\tpos\tdev/xavier/stein/bridge/engine/P\tnew\tbfr.a",
                    // not entries
                    "org/lwjgl/opengl/GL11\tglBegin\t(I)V\tglBegin\tdev/xavier/stein/X",
                    "ave\tam\t()V\tbeforeStartGame\t" + HOOKS + "\tbefore\tave.a",
                    "ave\tam\t()V\tafterStartGame\t" + HOOKS + "\tafter\tave.a",
                    "zx\tsteinCache\tLjava/lang/Object;\tx\t\tfield",
                    "[F\t<init>\t(I)V\tfloats\tdev/xavier/stein/bridge/engine/P\tnew\tbfr.a",
                    // overridden by the hand list
                    "beb\ta\t(Lbfd;Lpk;FFFFFF)V\trender\tdev/xavier/stein/gfx/SteinParticles\tbody");

    private static final List<String> EXTRA =
            List.of(
                    "# hand list",
                    "gfx\tbeb\ta\t(Lbfd;Lpk;FFFFFF)V\tUse ParticleSpawn.",
                    "gfx\tbct\ta\t(F)V\tUse EntityAppearance.",
                    "use\t" + HOOKS + "\tAn event.",
                    "use\t" + HOOKS + ".fov\tUse FovCompute.",
                    "use\tdev/xavier/stein/bridge/engine/ChatLines\tUse ChatLineAdded.");

    /** Only the GameHooks fov hook reaches its original. */
    private static final RewrittenTargets.Reach REACH =
            (startOwner, startName, owner, name, desc) -> startName.equals("fov");

    private static Map<String, RewrittenTargets.Entry> classify(List<String> extra) {
        return RewrittenTargets.classify(
                RewrittenTargets.parseRules(RULES), RewrittenTargets.Extra.parse(extra), REACH);
    }

    private static void parsing() {
        List<RewrittenTargets.Rule> rules = RewrittenTargets.parseRules(RULES);
        check("rules parsed", 17, rules.size());
        RewrittenTargets.Rule field = rules.get(14);
        check("field: newOwner defaults to the owner", "zx", field.newOwner());
        check("field: mode", "field", field.mode());
        check("global: no scope", null, rules.get(2).scope());
        check("scoped", "bjl.a(Lpr;FFFFFF)V", rules.get(3).scope());
    }

    private static void kinds() {
        Map<String, RewrittenTargets.Entry> e = classify(EXTRA);
        check("entries", 9, e.size());
        RewrittenTargets.Entry sin = e.get("ns.a(F)F");
        check("body kind", RewrittenTargets.Kind.BODY, sin.kind);
        check("body severity", "warn", sin.severity());
        check("body default use", true, sin.use.startsWith("Inject at HEAD or RETURN only"));

        RewrittenTargets.Entry fov = e.get("bfk.a(FZ)F");
        check("global kind", RewrittenTargets.Kind.REDIRECT, fov.kind);
        check("global, original still called: warn", "warn", fov.severity());
        check("use by hook method", "Use FovCompute.", fov.use);

        RewrittenTargets.Entry push = e.get("bfl.E()V");
        check("global, original gone: error", "error", push.severity());
        check("global default use", true, push.use.startsWith("Inject into the calling methods"));

        RewrittenTargets.Entry invisible = e.get("pr.ax()Z");
        check("scoped kind", RewrittenTargets.Kind.REDIRECT, invisible.kind);
        check("scoped: both scopes", 2, invisible.in.size());
        check("scoped severity", "error", invisible.severity());
        check("use by hook class", "An event.", invisible.use);

        RewrittenTargets.Entry draw = e.get("bfx.b()V");
        check("global covers scoped", true, draw.in.isEmpty());
        check(
                "global's destination",
                "dev/xavier/stein/gfx/SteinTessCapture.draw",
                draw.vias.get(0));

        RewrittenTargets.Entry chat = e.get("avt.a(Leu;IIZ)V");
        check("body covers scoped", RewrittenTargets.Kind.BODY, chat.kind);
        check("body: no scopes", true, chat.in.isEmpty());
        check("use by class", "Use ChatLineAdded.", chat.use);

        RewrittenTargets.Entry pos = e.get("cj.<init>(III)V");
        check("allocation in a scope", List.of("bfr.a"), List.copyOf(pos.in));

        check("no LWJGL entry", null, e.get("org/lwjgl/opengl/GL11.glBegin(I)V"));
        check("no before/after entry", null, e.get("ave.am()V"));
        check("no field entry", null, e.get("zx.steinCacheLjava/lang/Object;"));
        check("no array entry", null, e.get("[F.<init>(I)V"));
    }

    private static void overrides() {
        Map<String, RewrittenTargets.Entry> e = classify(EXTRA);
        RewrittenTargets.Entry particle = e.get("beb.a(Lbfd;Lpk;FFFFFF)V");
        check("gfx wins over body", RewrittenTargets.Kind.GFX, particle.kind);
        check("gfx severity", "error", particle.severity());
        check("gfx use", "Use ParticleSpawn.", particle.use);
        RewrittenTargets.Entry model = e.get("bct.a(F)V");
        check("gfx without a rule", RewrittenTargets.Kind.GFX, model.kind);
        check("gfx owner", "bct", model.owner);
        check("gfx name", "a", model.name);
        check("gfx desc", "(F)V", model.desc);

        List<String> extra = new java.util.ArrayList<>(EXTRA);
        extra.add("drops\tbfk\ta\t(FZ)F");
        extra.add("keeps\tbfl\tE\t()V");
        Map<String, RewrittenTargets.Entry> o = classify(extra);
        check("drops: error", "error", o.get("bfk.a(FZ)F").severity());
        check("keeps: warn", "warn", o.get("bfl.E()V").severity());
        check(
                "keeps: use",
                true,
                o.get("bfl.E()V").use.startsWith("Inject into this method itself"));
    }

    private static void names() {
        TargetNames n =
                new TargetNames(
                        List.of(
                                "CL: bfk net/minecraft/client/renderer/EntityRenderer",
                                "CL: bdb net/minecraft/client/multiplayer/WorldClient",
                                "CL: adm net/minecraft/world/World",
                                "CL: avh$a net/minecraft/client/settings/GameSettings$Options",
                                "MD: bfk/a (FZ)F net/minecraft/client/renderer/EntityRenderer/func_78481_a (FZ)F",
                                "MD: adm/j (F)F net/minecraft/world/World/func_72867_j (F)F",
                                "MD: bfk/b (F)V net/minecraft/client/renderer/EntityRenderer/func_1_b (F)V"),
                        List.of(
                                "searge,name,side,desc",
                                "func_78481_a,getFOVModifier,0,",
                                "func_72867_j,getRainStrength,2,"),
                        Map.of("bdb", List.of("adm")));
        check("mcp", "EntityRenderer.getFOVModifier", n.method("bfk", "a", "(FZ)F"));
        check("inherited", "WorldClient.getRainStrength", n.method("bdb", "j", "(F)F"));
        check("SRG name without MCP", "EntityRenderer.func_1_b", n.method("bfk", "b", "(F)V"));
        check("unknown method", "EntityRenderer.zz", n.method("bfk", "zz", "()V"));
        check(
                "library class",
                "List.get",
                n.method("java/util/List", "get", "(I)Ljava/lang/Object;"));
        check("inner class", "GameSettings.Options", n.simpleClass("avh$a"));
        check("scope", "EntityRenderer.getFOVModifier", n.scope("bfk.a(FZ)F"));
        check("scope, every overload", "EntityRenderer.a (every overload)", n.scope("bfk.a"));
    }

    private static void reach() {
        // dev/x/A.hook -> dev/x/B.helper -> bdb.j(F)F (WorldClient, inheriting
        // World.getRainStrength)
        byte[] a = type("dev/x/A", "hook", "dev/x/B", "helper", "(F)F", false);
        byte[] b = type("dev/x/B", "helper", "bdb", "j", "(F)F", false);
        byte[] c = type("dev/x/C", "other", "dev/x/D", "nothing", "()V", false);
        byte[] d = type("dev/x/E", "access", "bfk", "a", "(FZ)F", true);
        TargetReach r = new TargetReach(List.of(a, b, c, d), Map.of("bdb", List.of("adm")));
        check("through a helper", true, r.reaches("dev/x/A", "hook", "bdb", "j", "(F)F"));
        check("through the subclass", true, r.reaches("dev/x/A", "hook", "adm", "j", "(F)F"));
        check("other descriptor", false, r.reaches("dev/x/A", "hook", "bdb", "j", "(I)F"));
        check("unrelated", false, r.reaches("dev/x/C", "other", "bdb", "j", "(F)F"));
        check("access invokedynamic", true, r.reaches("dev/x/E", "access", "bfk", "a", "(FZ)F"));
    }

    /**
     * A class with one static method that calls {@code owner.name desc}: an invokestatic, or the
     * access rewrite's invokedynamic.
     */
    private static byte[] type(
            String cls, String method, String owner, String name, String desc, boolean indy) {
        ClassWriter w = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        w.visit(Opcodes.V21, Opcodes.ACC_PUBLIC, cls, null, "java/lang/Object", null);
        MethodVisitor m =
                w.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, method, "()V", null, null);
        m.visitCode();
        if (indy) {
            m.visitInvokeDynamicInsn(
                    name,
                    "()V",
                    new org.objectweb.asm.Handle(
                            Opcodes.H_INVOKESTATIC,
                            "dev/xavier/stein/bridge/core/GameAccess",
                            "bind",
                            "()V",
                            false),
                    5,
                    owner,
                    desc);
        } else {
            m.visitMethodInsn(Opcodes.INVOKESTATIC, owner, name, desc, false);
        }
        m.visitInsn(Opcodes.RETURN);
        m.visitMaxs(0, 0);
        m.visitEnd();
        w.visitEnd();
        return w.toByteArray();
    }

    private static void output() {
        TargetNames n = new TargetNames(List.of(), List.of(), Map.of());
        List<RewrittenTargets.Entry> list = RewrittenTargets.sorted(classify(EXTRA), n);
        check("gfx first", RewrittenTargets.Kind.GFX, list.get(0).kind);
        check("bodies last", RewrittenTargets.Kind.BODY, list.get(list.size() - 1).kind);
        String json = RewrittenTargets.json(list, n);
        check("json array", true, json.startsWith("[\n") && json.endsWith("]\n"));
        check(
                "json entry",
                true,
                json.contains(
                        "{\"owner\": \"bfk\", \"name\": \"a\", \"desc\": \"(FZ)F\", \"mcp\":"
                                + " \"bfk.a\", \"kind\": \"redirect\", \"severity\": \"warn\","
                                + " \"use\": \"Use FovCompute.\"}"));
        check(
                "json in",
                true,
                json.contains("\"in\": [\"biv.b(Lpk;DDDFF)V\", \"bjl.a(Lpr;FFFFFF)V\"]"));
        check("quote", "\"a\\\"b\\\\c\\n\\u0001\"", RewrittenTargets.quote("a\"b\\c\n\u0001"));
        check(
                "summary",
                "rewritten targets: 2 gfx, 5 redirect (3 global, 2 only inside some methods), 2 body;"
                        + " 6 error, 3 warn",
                RewrittenTargets.summary(list));
        String md = RewrittenTargets.markdown(list, n);
        check("markdown sections", true, md.contains("## Drawn by Stein GFX (2)"));
    }

    private static void check(String what, Object expected, Object actual) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            failures++;
            System.out.println("FAIL " + what + ": expected " + expected + ", got " + actual);
        }
    }
}
