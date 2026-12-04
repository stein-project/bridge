/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Every {@code HookSink} method is overridden by {@code Sinks} (or the classes it extends) and
 * forwards to each listener: every hook has a default, so a new one that {@code Sinks} misses would
 * compile and silently drop the events whenever there are two listeners. Read from the built Bridge
 * jar with ASM (the game is not needed).
 *
 * <p>Usage: SinksCoverage &lt;steinbridge.jar&gt;
 */
public final class SinksCoverage {

    private static final String PKG = "dev/xavier/stein/bridge/hooks/";
    private static final String SINK = PKG + "HookSink";

    private SinksCoverage() {}

    public static void main(String[] args) throws IOException {
        List<String> errors = new ArrayList<>();
        int checked = 0;
        try (ZipFile jar = new ZipFile(args[0])) {
            ClassNode sink = read(jar, SINK);
            Map<String, MethodNode> declared = new LinkedHashMap<>();
            for (String c = PKG + "Sinks"; c != null && c.startsWith(PKG); ) {
                ClassNode n = read(jar, c);
                for (MethodNode m : n.methods) {
                    declared.putIfAbsent(m.name + m.desc, m);
                }
                c = n.superName;
            }
            for (MethodNode m : sink.methods) {
                if ((m.access & (Opcodes.ACC_STATIC | Opcodes.ACC_PRIVATE | Opcodes.ACC_SYNTHETIC))
                        != 0) {
                    continue;
                }
                checked++;
                MethodNode own = declared.get(m.name + m.desc);
                if (own == null) {
                    errors.add("Sinks does not override " + m.name + m.desc);
                } else if (!forwards(own, m)) {
                    errors.add("Sinks." + m.name + m.desc + " does not call each listener's");
                }
            }
        }
        for (String e : errors) {
            System.out.println("FAIL: " + e);
        }
        if (checked == 0) {
            errors.add("no HookSink methods found");
        }
        System.out.println(
                errors.isEmpty()
                        ? "ALL TESTS PASSED (" + checked + " hooks forwarded)"
                        : errors.size() + " FAILURE(S)");
        System.exit(errors.isEmpty() ? 0 : 1);
    }

    /** Does {@code own} call the same method on a HookSink (the listeners')? */
    private static boolean forwards(MethodNode own, MethodNode m) {
        for (AbstractInsnNode i = own.instructions.getFirst(); i != null; i = i.getNext()) {
            if (i instanceof MethodInsnNode c
                    && c.getOpcode() == Opcodes.INVOKEINTERFACE
                    && c.owner.equals(SINK)
                    && c.name.equals(m.name)
                    && c.desc.equals(m.desc)) {
                return true;
            }
        }
        return false;
    }

    private static ClassNode read(ZipFile jar, String name) throws IOException {
        ZipEntry e = jar.getEntry(name + ".class");
        if (e == null) {
            throw new IOException(name + " is not in the jar");
        }
        try (InputStream in = jar.getInputStream(e)) {
            ClassNode n = new ClassNode();
            new ClassReader(in).accept(n, ClassReader.SKIP_FRAMES);
            return n;
        }
    }
}
