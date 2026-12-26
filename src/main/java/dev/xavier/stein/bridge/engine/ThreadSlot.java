/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.bridge.engine;

import java.util.function.Supplier;

/**
 * One object per thread, like {@link ThreadLocal}, for code asked many times per block.
 *
 * <p>The chunk builders ask for their scratch objects dozens of times for every smooth-lit block,
 * and ThreadLocal's own table, shared with every other thread local of the thread, answered with a
 * probe after a collision most of the time: 10 to 16% of the build threads. Here a small table by
 * thread id answers with one read and one comparison; a thread whose place is taken by another asks
 * the ThreadLocal, so the object of a thread is always the same one.
 */
final class ThreadSlot<T> {

    /** A power of two, above the threads the game keeps alive. */
    private static final int SIZE = 256;

    /** A thread and its object: read as one reference, so another thread never mixes two. */
    private record Slot<T>(Thread owner, T value) {}

    private final ThreadLocal<T> values;

    @SuppressWarnings("unchecked")
    private final Slot<T>[] slots = new Slot[SIZE];

    ThreadSlot(Supplier<T> first) {
        values = ThreadLocal.withInitial(first);
    }

    T get() {
        Thread t = Thread.currentThread();
        Slot<T> s = slots[(int) t.threadId() & (SIZE - 1)];
        return s != null && s.owner == t ? s.value : miss(t);
    }

    private T miss(Thread t) {
        T value = values.get();
        int i = (int) t.threadId() & (SIZE - 1);
        Slot<T> s = slots[i];
        if (s == null || !s.owner.isAlive()) {
            slots[i] = new Slot<>(t, value);
        }
        return value;
    }
}
