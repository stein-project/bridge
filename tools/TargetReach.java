/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.Handle;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Does a Bridge replacement still call the game's original? For the severity of a global redirect
 * in the rewritten-targets table ({@link RewrittenTargets}): when the method the patcher put in
 * place of every call site calls the original (as most event hooks do: they call the game and hand
 * the result to the mods), a mixin injected into the original's body still runs.
 *
 * <p>A static call graph of the Bridge classes (already with obfuscated game names, after the
 * access rewrite): plain invoke instructions, the access rewrite's invokedynamic (whose bootstrap
 * arguments carry the game member's owner and descriptor) and method handles in bootstrap arguments
 * (lambdas). A call through a MethodHandle looked up by name is invisible here: the hand-maintained
 * list declares those ("keeps").
 */
final class TargetReach {

    /** "owner.name" -> the calls of each method of that name: "owner.name desc" strings. */
    private final Map<String, List<String>> calls = new HashMap<>();

    /** Obfuscated game class -> its direct supertypes. */
    private final Map<String, List<String>> supers;

    TargetReach(Iterable<byte[]> classFiles, Map<String, List<String>> supers) {
        this.supers = supers;
        for (byte[] bytes : classFiles) {
            index(bytes);
        }
    }

    /**
     * True if some method named {@code startName} of {@code startOwner} (any descriptor: the
     * patcher erases reference types) reaches a call to the original.
     */
    boolean reaches(String startOwner, String startName, String owner, String name, String desc) {
        Deque<String> todo = new ArrayDeque<>();
        Set<String> seen = new HashSet<>();
        todo.add(startOwner + "." + startName);
        while (!todo.isEmpty()) {
            String m = todo.poll();
            if (!seen.add(m)) {
                continue;
            }
            for (String call : calls.getOrDefault(m, List.of())) {
                String[] c = call.split(" ");
                int dot = c[0].lastIndexOf('.');
                String callOwner = c[0].substring(0, dot);
                String callName = c[0].substring(dot + 1);
                // an inherited method is called through the subclass or the superclass alike
                if (callName.equals(name)
                        && c[1].equals(desc)
                        && (isA(callOwner, owner) || isA(owner, callOwner))) {
                    return true;
                }
                if (calls.containsKey(c[0])) {
                    todo.add(c[0]);
                }
            }
        }
        return false;
    }

    /** Is {@code c} the class {@code target} or one of its subclasses? */
    private boolean isA(String c, String target) {
        Deque<String> todo = new ArrayDeque<>(List.of(c));
        for (int i = 0; !todo.isEmpty() && i < 64; i++) {
            String x = todo.poll();
            if (x.equals(target)) {
                return true;
            }
            todo.addAll(supers.getOrDefault(x, List.of()));
        }
        return false;
    }

    private void index(byte[] bytes) {
        new ClassReader(bytes)
                .accept(
                        new ClassVisitor(Opcodes.ASM9) {
                            private String owner;

                            @Override
                            public void visit(
                                    int v, int a, String name, String s, String sup, String[] i) {
                                owner = name;
                            }

                            @Override
                            public MethodVisitor visitMethod(
                                    int a, String name, String desc, String s, String[] e) {
                                List<String> out =
                                        calls.computeIfAbsent(
                                                owner + "." + name, k -> new ArrayList<>());
                                return new Calls(out);
                            }
                        },
                        ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
    }

    /** Collects the calls of one method. */
    private static final class Calls extends MethodVisitor {
        private final List<String> out;

        Calls(List<String> out) {
            super(Opcodes.ASM9);
            this.out = out;
        }

        @Override
        public void visitMethodInsn(int op, String owner, String name, String desc, boolean itf) {
            out.add(owner + "." + name + " " + desc);
        }

        @Override
        public void visitInvokeDynamicInsn(String name, String desc, Handle bsm, Object... args) {
            // The access rewrite: (kind, declaring owner, member descriptor).
            if (args.length == 3
                    && args[0] instanceof Integer
                    && args[1] instanceof String owner
                    && args[2] instanceof String memberDesc) {
                out.add(owner + "." + name + " " + memberDesc);
            }
            for (Object arg : args) {
                if (arg instanceof Handle h) {
                    out.add(h.getOwner() + "." + h.getName() + " " + h.getDesc());
                }
            }
        }
    }
}
