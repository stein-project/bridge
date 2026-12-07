/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.gfx.vk;

import static org.lwjgl.vulkan.VK10.VK_NULL_HANDLE;
import static org.lwjgl.vulkan.VK10.vkQueueSubmit;

import dev.xavier.stein.bridge.engine.ThreadPriorities;

import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.lwjgl.vulkan.VkQueue;
import org.lwjgl.vulkan.VkSubmitInfo;
import org.lwjgl.vulkan.VkTimelineSemaphoreSubmitInfo;

import java.util.concurrent.locks.LockSupport;

/**
 * The thread that owns the Vulkan queue: it submits the command buffers the render thread finished
 * and presents the frames, in the order they were handed over.
 *
 * <p>Submitting (the driver checks and patches the command buffers), acquiring the swapchain image
 * and presenting ran on the render thread at the end of every frame: up to a third of a frame at a
 * high frame rate, and the submit grew to 0.1-0.35 ms in the frames that run a tick. Now the render
 * thread ends its command buffers, takes the timeline values as before (so every fence and wait
 * keeps its meaning) and hands them here; the queue sees the same submissions in the same order. A
 * host wait on a value not yet submitted is allowed with a timeline semaphore, so waits need no
 * change. Only this thread touches the queue, as Vulkan requires. {@code
 * -Dsteinbridge.gfx.vkQueueThread=false} submits and presents on the render thread.
 */
final class SteinVkQueue {

    static final boolean ON = SteinVkOptions.QUEUE_THREAD;

    private static final int SIZE = 64; // a power of two

    /** What a job does. */
    private static final int SUBMIT = 1;

    private static final int PRESENT = 2;

    /** One handed-over job; the ring's objects are reused, written before the tail moves. */
    private static final class Job {
        int kind;
        VkCommandBuffer early;
        VkCommandBuffer main;
        long value;
        long wait;
        int waitStage;
        long signal;
        SteinVkSwapchain.Present present;
    }

    private final Job[] ring = new Job[SIZE];
    private final SteinVkDevice device;
    private final long timeline;
    private final VkQueue queue;
    private final Thread thread;

    // head: next job to run (this thread); tail: next free slot (the render thread)
    private volatile long head;
    private volatile long tail;
    private volatile boolean stopping;
    private volatile Throwable failure;

    SteinVkQueue(SteinVkDevice device, VkQueue queue, long timeline) {
        this.device = device;
        this.queue = queue;
        this.timeline = timeline;
        for (int i = 0; i < SIZE; i++) {
            ring[i] = new Job();
        }
        thread = new Thread(this::loop, "Stein Vulkan queue");
        thread.setDaemon(true);
        ThreadPriorities.frameWorker(thread);
        thread.start();
    }

    /** Hands over a submission (render thread). */
    void submit(
            VkCommandBuffer early,
            VkCommandBuffer main,
            long value,
            long wait,
            int waitStage,
            long signal) {
        Job j = claim();
        j.kind = SUBMIT;
        j.early = early;
        j.main = main;
        j.value = value;
        j.wait = wait;
        j.waitStage = waitStage;
        j.signal = signal;
        j.present = null;
        publish();
    }

    /** Hands over a presentation (render thread). */
    void present(SteinVkSwapchain.Present p) {
        Job j = claim();
        j.kind = PRESENT;
        j.early = null;
        j.main = null;
        j.present = p;
        publish();
    }

    /** Waits until every job handed over has run (render thread; before the device goes idle). */
    void drain() {
        while (head != tail) {
            rethrow();
            Thread.onSpinWait();
            LockSupport.unpark(thread);
        }
        rethrow();
    }

    /** Drains and ends the thread. */
    void stop() {
        drain();
        stopping = true;
        LockSupport.unpark(thread);
        try {
            thread.join(5_000L);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** An error of this thread, thrown on the render thread (the next submit or wait). */
    void rethrow() {
        Throwable t = failure;
        if (t != null) {
            failure = null;
            if (t instanceof RuntimeException r) {
                throw r;
            }
            if (t instanceof Error e) {
                throw e;
            }
            throw new IllegalStateException(t);
        }
    }

    private Job claim() {
        rethrow();
        long t = tail;
        // full (64 jobs ahead: never seen): wait for the thread to catch up
        while (t - head >= SIZE) {
            LockSupport.unpark(thread);
            Thread.onSpinWait();
        }
        return ring[(int) (t & (SIZE - 1))];
    }

    private void publish() {
        tail = tail + 1;
        LockSupport.unpark(thread);
    }

    private void loop() {
        int idle = 0;
        while (true) {
            long h = head;
            if (h == tail) {
                if (stopping) {
                    return;
                }
                if (++idle < 200) {
                    Thread.onSpinWait();
                } else {
                    LockSupport.parkNanos(1_000_000L);
                }
                continue;
            }
            idle = 0;
            Job j = ring[(int) (h & (SIZE - 1))];
            try {
                if (j.kind == SUBMIT) {
                    run(j.early, j.main, j.value, j.wait, j.waitStage, j.signal);
                } else {
                    j.present.run();
                }
            } catch (Throwable e) {
                failure = e;
            }
            j.early = null;
            j.main = null;
            j.present = null;
            head = h + 1;
        }
    }

    /**
     * One vkQueueSubmit (this thread, or the render thread when the thread is off): the command
     * buffers (either may be null), the timeline value to signal, an optional binary semaphore to
     * wait for at {@code waitStage} and one to signal.
     */
    void run(
            VkCommandBuffer early,
            VkCommandBuffer main,
            long value,
            long wait,
            int waitStage,
            long signal) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            boolean two = signal != VK_NULL_HANDLE;
            VkTimelineSemaphoreSubmitInfo t =
                    VkTimelineSemaphoreSubmitInfo.calloc(stack)
                            .sType$Default()
                            .pSignalSemaphoreValues(
                                    two ? stack.longs(value, 0L) : stack.longs(value));
            VkSubmitInfo s =
                    VkSubmitInfo.calloc(stack)
                            .sType$Default()
                            .pNext(t.address())
                            .pSignalSemaphores(
                                    two ? stack.longs(timeline, signal) : stack.longs(timeline));
            if (early != null && main != null) {
                s.pCommandBuffers(stack.pointers(early, main));
            } else if (main != null) {
                s.pCommandBuffers(stack.pointers(main));
            } else if (early != null) {
                s.pCommandBuffers(stack.pointers(early));
            }
            if (wait != VK_NULL_HANDLE) {
                s.waitSemaphoreCount(1)
                        .pWaitSemaphores(stack.longs(wait))
                        .pWaitDstStageMask(stack.ints(waitStage));
            }
            SteinVkDevice.check(vkQueueSubmit(queue, s, VK_NULL_HANDLE), "submit");
        }
    }

    SteinVkDevice device() {
        return device;
    }
}
