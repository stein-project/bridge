/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.gfx.vk;

import static org.lwjgl.glfw.GLFW.glfwGetFramebufferSize;
import static org.lwjgl.vulkan.EXTSwapchainColorspace.VK_COLOR_SPACE_EXTENDED_SRGB_LINEAR_EXT;
import static org.lwjgl.vulkan.KHRSurface.VK_COMPOSITE_ALPHA_OPAQUE_BIT_KHR;
import static org.lwjgl.vulkan.KHRSurface.VK_PRESENT_MODE_FIFO_KHR;
import static org.lwjgl.vulkan.KHRSurface.VK_PRESENT_MODE_FIFO_RELAXED_KHR;
import static org.lwjgl.vulkan.KHRSurface.VK_PRESENT_MODE_IMMEDIATE_KHR;
import static org.lwjgl.vulkan.KHRSurface.VK_PRESENT_MODE_MAILBOX_KHR;
import static org.lwjgl.vulkan.KHRSurface.vkGetPhysicalDeviceSurfaceCapabilitiesKHR;
import static org.lwjgl.vulkan.KHRSurface.vkGetPhysicalDeviceSurfaceFormatsKHR;
import static org.lwjgl.vulkan.KHRSurface.vkGetPhysicalDeviceSurfacePresentModesKHR;
import static org.lwjgl.vulkan.KHRSwapchain.VK_ERROR_OUT_OF_DATE_KHR;
import static org.lwjgl.vulkan.KHRSwapchain.VK_IMAGE_LAYOUT_PRESENT_SRC_KHR;
import static org.lwjgl.vulkan.KHRSwapchain.VK_SUBOPTIMAL_KHR;
import static org.lwjgl.vulkan.KHRSwapchain.vkAcquireNextImageKHR;
import static org.lwjgl.vulkan.KHRSwapchain.vkCreateSwapchainKHR;
import static org.lwjgl.vulkan.KHRSwapchain.vkDestroySwapchainKHR;
import static org.lwjgl.vulkan.KHRSwapchain.vkGetSwapchainImagesKHR;
import static org.lwjgl.vulkan.KHRSwapchain.vkQueuePresentKHR;
import static org.lwjgl.vulkan.VK10.VK_COMMAND_BUFFER_LEVEL_PRIMARY;
import static org.lwjgl.vulkan.VK10.VK_COMMAND_BUFFER_USAGE_ONE_TIME_SUBMIT_BIT;
import static org.lwjgl.vulkan.VK10.VK_COMMAND_POOL_CREATE_RESET_COMMAND_BUFFER_BIT;
import static org.lwjgl.vulkan.VK10.VK_FILTER_LINEAR;
import static org.lwjgl.vulkan.VK10.VK_FILTER_NEAREST;
import static org.lwjgl.vulkan.VK10.VK_FORMAT_B8G8R8A8_UNORM;
import static org.lwjgl.vulkan.VK10.VK_FORMAT_FEATURE_BLIT_DST_BIT;
import static org.lwjgl.vulkan.VK10.VK_FORMAT_R16G16B16A16_SFLOAT;
import static org.lwjgl.vulkan.VK10.VK_FORMAT_R8G8B8A8_UNORM;
import static org.lwjgl.vulkan.VK10.VK_FORMAT_UNDEFINED;
import static org.lwjgl.vulkan.VK10.VK_IMAGE_ASPECT_COLOR_BIT;
import static org.lwjgl.vulkan.VK10.VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL;
import static org.lwjgl.vulkan.VK10.VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL;
import static org.lwjgl.vulkan.VK10.VK_IMAGE_LAYOUT_UNDEFINED;
import static org.lwjgl.vulkan.VK10.VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT;
import static org.lwjgl.vulkan.VK10.VK_IMAGE_USAGE_TRANSFER_DST_BIT;
import static org.lwjgl.vulkan.VK10.VK_NOT_READY;
import static org.lwjgl.vulkan.VK10.VK_NULL_HANDLE;
import static org.lwjgl.vulkan.VK10.VK_PIPELINE_STAGE_TRANSFER_BIT;
import static org.lwjgl.vulkan.VK10.VK_SHARING_MODE_EXCLUSIVE;
import static org.lwjgl.vulkan.VK10.VK_SUCCESS;
import static org.lwjgl.vulkan.VK10.VK_TIMEOUT;
import static org.lwjgl.vulkan.VK10.vkAllocateCommandBuffers;
import static org.lwjgl.vulkan.VK10.vkBeginCommandBuffer;
import static org.lwjgl.vulkan.VK10.vkCmdBlitImage;
import static org.lwjgl.vulkan.VK10.vkCmdClearColorImage;
import static org.lwjgl.vulkan.VK10.vkCreateCommandPool;
import static org.lwjgl.vulkan.VK10.vkCreateSemaphore;
import static org.lwjgl.vulkan.VK10.vkDestroyCommandPool;
import static org.lwjgl.vulkan.VK10.vkDestroySemaphore;
import static org.lwjgl.vulkan.VK10.vkDeviceWaitIdle;
import static org.lwjgl.vulkan.VK10.vkEndCommandBuffer;
import static org.lwjgl.vulkan.VK10.vkGetPhysicalDeviceFormatProperties;

import dev.xavier.stein.bridge.core.CoreOptions;
import dev.xavier.stein.bridge.core.Log;
import dev.xavier.stein.gfx.SteinGpuWait;
import dev.xavier.stein.gfx.SteinHdr;

import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.EXTHdrMetadata;
import org.lwjgl.vulkan.VkClearColorValue;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.lwjgl.vulkan.VkCommandBufferAllocateInfo;
import org.lwjgl.vulkan.VkCommandBufferBeginInfo;
import org.lwjgl.vulkan.VkCommandPoolCreateInfo;
import org.lwjgl.vulkan.VkFormatProperties;
import org.lwjgl.vulkan.VkHdrMetadataEXT;
import org.lwjgl.vulkan.VkImageBlit;
import org.lwjgl.vulkan.VkImageSubresourceRange;
import org.lwjgl.vulkan.VkPresentInfoKHR;
import org.lwjgl.vulkan.VkSemaphoreCreateInfo;
import org.lwjgl.vulkan.VkSurfaceCapabilitiesKHR;
import org.lwjgl.vulkan.VkSurfaceFormatKHR;
import org.lwjgl.vulkan.VkSwapchainCreateInfoKHR;

import java.nio.IntBuffer;
import java.nio.LongBuffer;
import java.util.ArrayDeque;

/**
 * The window's swapchain: where the game's screen goes at the end of each frame.
 *
 * <p>The screen is a texture of ours in OpenGL's row order (row 0 at the bottom, see {@link
 * SteinVkDevice}); the swapchain image has row 0 at the top. Presenting is a blit that flips the
 * rows (and scales, in the frame where the window has already changed size and the game has not
 * rebuilt its screen yet), after which the frame's whole work goes in one submission that waits for
 * the acquired image and signals the semaphore the presentation waits for.
 *
 * <p>VSync is the present mode: FIFO with VSync (FIFO_RELAXED when the latency fix is on, the
 * counterpart of OpenGL's adaptive swap interval: a late frame goes out at once instead of waiting
 * a whole refresh), IMMEDIATE without it (MAILBOX, then FIFO, where the driver has no IMMEDIATE).
 * At most {@link #FRAMES} frames in flight: before reusing a slot, the CPU waits for the GPU to
 * finish the frame that used it.
 *
 * <p>Vulkan backend only.
 */
final class SteinVkSwapchain {

    /** Frames the CPU may record ahead of the GPU. */
    private static final int FRAMES = 2;

    /**
     * FIFO_RELAXED with VSync; {@code -Dsteinbridge.opt.noVsyncLatencyFix=true} goes back to plain
     * FIFO (the same option as OpenGL's adaptive swap interval).
     */
    private static final boolean LATENCY_FIX = !CoreOptions.NO_VSYNC_LATENCY_FIX;

    /** Presentations an old swapchain and its semaphores are kept for after being replaced. */
    private static final int KEEP_OLD = FRAMES + 1;

    /** Rebuilds of the swapchain logged one by one before only every power of two is. */
    private static final int FREE_REBUILD_LINES = 6;

    private final SteinVkDevice device;
    private final long surface;
    private final long window;

    private long swapchain = VK_NULL_HANDLE;
    private long[] images = new long[0];
    private long[] presentReady = new long[0];
    private int width;
    private int height;
    private int format;
    private int colorSpace;
    private boolean blitLinear;

    /** Built for HDR output (scRGB, {@link SteinHdr}). */
    private boolean hdr;

    private final long[] acquired = new long[FRAMES];
    private final long[] frameValue = new long[FRAMES];
    private int slot;

    private static final int VSYNC_OFF = 0;
    private static final int VSYNC_ON = 1;

    /** No tearing and no waiting: each refresh shows the newest finished frame (MAILBOX). */
    private static final int VSYNC_FAST = 2;

    private int vsync = VSYNC_ON;

    /** VSync as the render thread last asked (the presenting thread rebuilds when it differs). */
    private volatile int vsyncWanted = VSYNC_ON;

    /** The window has MAILBOX. */
    private boolean mailbox;

    private boolean stale = true;

    /** Why {@link #stale} was last set: goes into the rebuild's log line. */
    private String staleWhy = "first frame";

    private int rebuilds;
    private long firstRebuildAt;

    /** The video memory in the log; null without VK_EXT_memory_budget. */
    private final SteinVkBudget budget;

    private int modeLogged = -1;

    /** The last surface query was refused (logged once per refusal). */
    private boolean capsRefused;

    /** The window's size, asked once per frame (reused: no allocation per frame). */
    private final int[] sizeW = new int[1];

    private final int[] sizeH = new int[1];

    /**
     * Swapchains replaced and the semaphores of their images, with the presentation count when they
     * were: a present may still wait on them after the device goes idle (nothing in Vulkan 1.2 says
     * when it is done), so they go a few presentations later.
     */
    private final ArrayDeque<long[]> old = new ArrayDeque<>();

    private long presents;

    SteinVkSwapchain(SteinVkDevice device, long surface, long window) {
        this.device = device;
        this.surface = surface;
        this.window = window;
        this.budget = device.memoryBudget ? new SteinVkBudget(device.physical()) : null;
        try (MemoryStack stack = MemoryStack.stackPush()) {
            for (int i = 0; i < FRAMES; i++) {
                acquired[i] = semaphore(stack);
            }
            // whether the window offers HDR, known from the start (a minimized window builds no
            // swapchain, and the option would stay unavailable)
            surfaceFormat(stack);
            mailbox = has(presentModes(stack), VK_PRESENT_MODE_MAILBOX_KHR);
        }
    }

    /** The swapchain is rebuilt on the thread that presents. */
    void vsync(boolean on, boolean fast) {
        vsyncWanted = !on ? VSYNC_OFF : fast ? VSYNC_FAST : VSYNC_ON;
    }

    /** Whether the window has MAILBOX, the fast VSync's mode. */
    boolean mailbox() {
        return mailbox;
    }

    /**
     * Presents {@code screen} and submits the frame. Minimized (no area) or with the window out of
     * date, it only submits: the frame was drawn, there is nowhere to show it.
     */
    void present(SteinVkTexture screen) {
        SteinVkDebug.frame();
        if (budget != null) {
            budget.frame();
        }
        // the slot's previous frame must be done before its semaphore is used again
        long t0 = System.nanoTime();
        long previous = frameValue[slot];
        if (!device.waitValue(previous, SteinGpuWait.SLICE_NANOS)) {
            SteinGpuWait.await("previous frame", 0L, ns -> device.waitValue(previous, ns));
        }
        SteinGpuWait.done("previous frame", System.nanoTime() - t0);
        SteinVkQueue q = device.queueThread();
        if (q != null) {
            presentThroughQueue(q, screen);
        } else {
            presentHere(screen);
        }
    }

    // ---- presenting on the queue thread ({@link SteinVkQueue}) ----

    /**
     * One frame's presentation, run by the queue thread after the frame's submission: what the
     * render thread knew (the screen, the window's size, the timeline value to signal).
     */
    final class Present {
        // The screen as it was handed over: its texture can be destroyed (a resize) before this
        // runs, which clears the texture's handle at once; the image itself only goes after the
        // GPU passes the render thread's next value, after this blit.
        private long screenImage;
        private int screenWidth;
        private int screenHeight;
        private int slot;
        private long value;
        private int windowW;
        private int windowH;

        void run() {
            presentOnQueue(this);
        }
    }

    private final Present[] jobs = {new Present(), new Present()};

    /** The queue thread's own command pool and one command buffer per slot (its thread only). */
    private long blitPool = VK_NULL_HANDLE;

    private final VkCommandBuffer[] blitCmds = new VkCommandBuffer[FRAMES];

    /**
     * Render thread: the screen goes to TRANSFER_SRC at the end of the frame's work and stays there
     * (the next frame's first use moves it on, after the blit in the queue's order); the frame is
     * submitted and the presentation handed over with a timeline value of its own.
     */
    private void presentThroughQueue(SteinVkQueue q, SteinVkTexture screen) {
        glfwGetFramebufferSize(window, sizeW, sizeH);
        screen.toLayout(device.outside(), VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL);
        device.submit();
        Present p = jobs[slot];
        p.screenImage = screen.image();
        p.screenWidth = screen.width();
        p.screenHeight = screen.height();
        p.slot = slot;
        p.windowW = sizeW[0];
        p.windowH = sizeH[0];
        p.value = device.reserveValue();
        frameValue[slot] = p.value;
        q.present(p);
        slot = (slot + 1) % FRAMES;
    }

    /** Queue thread: rebuild if needed, acquire, blit, submit with the frame's value, present. */
    private void presentOnQueue(Present p) {
        int s = p.slot;
        boolean resized = p.windowW != width || p.windowH != height;
        if (stale || vsyncWanted != vsync || hdr != SteinHdr.scRgb() || resized) {
            String why =
                    vsyncWanted != vsync
                            ? "vsync"
                            : stale
                                    ? staleWhy
                                    : hdr != SteinHdr.scRgb() ? "HDR switched" : "window size";
            vsync = vsyncWanted;
            if (!recreate(p.windowW, p.windowH)) {
                signalOnly(p.value);
                return;
            }
            rebuilt(why);
        }
        int index;
        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer ip = stack.mallocInt(1);
            int r =
                    vkAcquireNextImageKHR(
                            device.vk(),
                            swapchain,
                            SteinGpuWait.SLICE_NANOS,
                            acquired[s],
                            VK_NULL_HANDLE,
                            ip);
            if (r == VK_TIMEOUT || r == VK_NOT_READY || r == VK_ERROR_OUT_OF_DATE_KHR) {
                // no image now: this frame is not shown (the work is done), the next one retries
                stale = r == VK_ERROR_OUT_OF_DATE_KHR || stale;
                if (r == VK_ERROR_OUT_OF_DATE_KHR) {
                    staleWhy = "out of date (acquire)";
                } else {
                    Log.warn("gfx", "vulkan: no swapchain image within a second: frame dropped");
                }
                signalOnly(p.value);
                return;
            }
            if (r == VK_SUBOPTIMAL_KHR) {
                stale = true;
                staleWhy = "suboptimal (acquire)";
            } else {
                SteinVkDevice.check(r, "acquire swapchain image");
            }
            index = ip.get(0);
        }
        VkCommandBuffer c = blitCommands(s);
        blitInto(c, p.screenImage, p.screenWidth, p.screenHeight, images[index]);
        if (hdr) {
            metadata();
        }
        SteinVkDevice.check(vkEndCommandBuffer(c), "end blit command buffer");
        long ready = presentReady[index];
        device.queueThread()
                .run(null, c, p.value, acquired[s], VK_PIPELINE_STAGE_TRANSFER_BIT, ready);
        queuePresent(index, ready);
        presents++;
        while (!old.isEmpty() && presents - old.peek()[0] >= KEEP_OLD) {
            destroyOld(old.poll());
        }
    }

    /** The frame's value signalled with no work (nothing to present to). */
    private void signalOnly(long value) {
        device.queueThread().run(null, null, value, VK_NULL_HANDLE, 0, VK_NULL_HANDLE);
    }

    /**
     * Slot {@code s}'s blit command buffer, begun: the render thread waited for the slot's previous
     * frame value before handing this one over, so the last use of it is done.
     */
    private VkCommandBuffer blitCommands(int s) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            if (blitPool == VK_NULL_HANDLE) {
                LongBuffer lp = stack.mallocLong(1);
                SteinVkDevice.check(
                        vkCreateCommandPool(
                                device.vk(),
                                VkCommandPoolCreateInfo.calloc(stack)
                                        .sType$Default()
                                        .flags(VK_COMMAND_POOL_CREATE_RESET_COMMAND_BUFFER_BIT)
                                        .queueFamilyIndex(device.family()),
                                null,
                                lp),
                        "blit command pool");
                blitPool = lp.get(0);
                PointerBuffer pp = stack.mallocPointer(FRAMES);
                SteinVkDevice.check(
                        vkAllocateCommandBuffers(
                                device.vk(),
                                VkCommandBufferAllocateInfo.calloc(stack)
                                        .sType$Default()
                                        .commandPool(blitPool)
                                        .level(VK_COMMAND_BUFFER_LEVEL_PRIMARY)
                                        .commandBufferCount(FRAMES),
                                pp),
                        "blit command buffers");
                for (int i = 0; i < FRAMES; i++) {
                    blitCmds[i] = new VkCommandBuffer(pp.get(i), device.vk());
                }
            }
            VkCommandBuffer c = blitCmds[s];
            SteinVkDevice.check(
                    vkBeginCommandBuffer(
                            c,
                            VkCommandBufferBeginInfo.calloc(stack)
                                    .sType$Default()
                                    .flags(VK_COMMAND_BUFFER_USAGE_ONE_TIME_SUBMIT_BIT)),
                    "begin blit command buffer");
            return c;
        }
    }

    private void queuePresent(int index, long ready) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            VkPresentInfoKHR info =
                    VkPresentInfoKHR.calloc(stack)
                            .sType$Default()
                            .pWaitSemaphores(stack.longs(ready))
                            .swapchainCount(1)
                            .pSwapchains(stack.longs(swapchain))
                            .pImageIndices(stack.ints(index));
            int r = vkQueuePresentKHR(device.queue(), info);
            if (r == VK_ERROR_OUT_OF_DATE_KHR || r == VK_SUBOPTIMAL_KHR) {
                stale = true;
                staleWhy =
                        r == VK_SUBOPTIMAL_KHR ? "suboptimal (present)" : "out of date (present)";
            } else {
                SteinVkDevice.check(r, "present");
            }
        }
    }

    // ---- presenting on the render thread (the queue thread off) ----

    private void presentHere(SteinVkTexture screen) {
        if (vsyncWanted != vsync) {
            vsync = vsyncWanted;
            stale = true;
            staleWhy = "vsync";
        }
        if (stale || hdr != SteinHdr.scRgb() || sizeChanged()) {
            String why =
                    stale ? staleWhy : hdr != SteinHdr.scRgb() ? "HDR switched" : "window size";
            if (!recreate()) {
                frameValue[slot] = device.submit(VK_NULL_HANDLE, 0, VK_NULL_HANDLE);
                return;
            }
            rebuilt(why);
        }
        int index;
        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer ip = stack.mallocInt(1);
            long a0 = System.nanoTime();
            int r;
            // In slices, never forever: a driver that holds the images back leaves a line in the
            // log every second instead of a silent frozen screen.
            while ((r =
                                    vkAcquireNextImageKHR(
                                            device.vk(),
                                            swapchain,
                                            SteinGpuWait.SLICE_NANOS,
                                            acquired[slot],
                                            VK_NULL_HANDLE,
                                            ip))
                            == VK_TIMEOUT
                    || r == VK_NOT_READY) {
                Log.warn(
                        "gfx",
                        "vulkan: still waiting for a swapchain image: "
                                + (System.nanoTime() - a0) / 1_000_000L
                                + " ms so far");
            }
            SteinGpuWait.done("swapchain image", System.nanoTime() - a0);
            if (r == VK_ERROR_OUT_OF_DATE_KHR) {
                stale = true;
                staleWhy = "out of date (acquire)";
                frameValue[slot] = device.submit(VK_NULL_HANDLE, 0, VK_NULL_HANDLE);
                return;
            }
            if (r == VK_SUBOPTIMAL_KHR) {
                stale = true; // still presentable: this frame goes out, the next one recreates
                staleWhy = "suboptimal (acquire)";
            } else {
                SteinVkDevice.check(r, "acquire swapchain image");
            }
            index = ip.get(0);
        }
        blit(screen, images[index]);
        if (hdr) {
            metadata();
        }
        long ready = presentReady[index];
        frameValue[slot] = device.submit(acquired[slot], VK_PIPELINE_STAGE_TRANSFER_BIT, ready);
        try (MemoryStack stack = MemoryStack.stackPush()) {
            VkPresentInfoKHR info =
                    VkPresentInfoKHR.calloc(stack)
                            .sType$Default()
                            .pWaitSemaphores(stack.longs(ready))
                            .swapchainCount(1)
                            .pSwapchains(stack.longs(swapchain))
                            .pImageIndices(stack.ints(index));
            int r = vkQueuePresentKHR(device.queue(), info);
            if (r == VK_ERROR_OUT_OF_DATE_KHR || r == VK_SUBOPTIMAL_KHR) {
                stale = true;
                staleWhy =
                        r == VK_SUBOPTIMAL_KHR ? "suboptimal (present)" : "out of date (present)";
            } else {
                SteinVkDevice.check(r, "present");
            }
        }
        slot = (slot + 1) % FRAMES;
        presents++;
        while (!old.isEmpty() && presents - old.peek()[0] >= KEEP_OLD) {
            destroyOld(old.poll());
        }
    }

    /**
     * Copies the screen into the swapchain image, flipping the rows. When their sizes differ (the
     * frame a resize is caught in, or a window the driver will not size so), the picture keeps its
     * proportion, centred on black, instead of being stretched.
     */
    private void blit(SteinVkTexture screen, long image) {
        VkCommandBuffer c = device.outside();
        screen.toLayout(c, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL);
        blitInto(c, screen.image(), screen.width(), screen.height(), image);
        screen.toRest(c);
    }

    /**
     * The blit into {@code image} on {@code c}, the screen already in TRANSFER_SRC (and left
     * there): the image from undefined to TRANSFER_DST and on to PRESENT_SRC.
     */
    private void blitInto(VkCommandBuffer c, long screenImage, int sw, int sh, long image) {
        SteinVkBarriers.layout(
                c,
                image,
                VK_IMAGE_ASPECT_COLOR_BIT,
                0,
                1,
                1,
                VK_IMAGE_LAYOUT_UNDEFINED,
                VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL,
                // after the presentation engine: chained to the acquire wait (transfer stage)
                VK_IMAGE_LAYOUT_PRESENT_SRC_KHR);
        int dx = 0;
        int dy = 0;
        int dw = width;
        int dh = height;
        if ((long) sw * height != (long) sh * width) {
            // fit: the largest rectangle of the screen's proportion inside the image
            if ((long) sw * height > (long) sh * width) {
                dh = Math.max(1, (int) ((long) width * sh / sw));
                dy = (height - dh) / 2;
            } else {
                dw = Math.max(1, (int) ((long) height * sw / sh));
                dx = (width - dw) / 2;
            }
            clearBlack(c, image);
        }
        try (MemoryStack stack = MemoryStack.stackPush()) {
            VkImageBlit.Buffer region = VkImageBlit.calloc(1, stack);
            region.get(0)
                    .srcSubresource(
                            r ->
                                    r.aspectMask(VK_IMAGE_ASPECT_COLOR_BIT)
                                            .mipLevel(0)
                                            .baseArrayLayer(0)
                                            .layerCount(1))
                    .dstSubresource(
                            r ->
                                    r.aspectMask(VK_IMAGE_ASPECT_COLOR_BIT)
                                            .mipLevel(0)
                                            .baseArrayLayer(0)
                                            .layerCount(1));
            region.get(0).srcOffsets(0).set(0, 0, 0);
            region.get(0).srcOffsets(1).set(sw, sh, 1);
            // OpenGL's row 0 (the bottom) becomes the swapchain's last row
            region.get(0).dstOffsets(0).set(dx, dy + dh, 0);
            region.get(0).dstOffsets(1).set(dx + dw, dy, 1);
            boolean scaled = sw != dw || sh != dh;
            vkCmdBlitImage(
                    c,
                    screenImage,
                    VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL,
                    image,
                    VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL,
                    region,
                    scaled && blitLinear ? VK_FILTER_LINEAR : VK_FILTER_NEAREST);
        }
        SteinVkBarriers.layout(
                c,
                image,
                VK_IMAGE_ASPECT_COLOR_BIT,
                0,
                1,
                1,
                VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL,
                VK_IMAGE_LAYOUT_PRESENT_SRC_KHR);
    }

    /** The calibration the system was last told about (peak and white packed); -1 for none. */
    private long metadataFor = -1;

    /**
     * With HDR output, tells the system the picture's light levels (VK_EXT_hdr_metadata): scRGB's
     * primaries (BT.709) and white point (D65), the calibration's peak as the most light and the
     * paper white as the frame average. Windows and the screen then know the game is HDR and how
     * bright it goes. Again only when the calibration changes.
     */
    private void metadata() {
        if (!device.hdrMetadata) {
            return;
        }
        int peak = SteinHdr.peakNits();
        int white = SteinHdr.whiteNits();
        long key = (long) peak << 32 | white;
        if (key == metadataFor) {
            return;
        }
        metadataFor = key;
        try (MemoryStack stack = MemoryStack.stackPush()) {
            VkHdrMetadataEXT.Buffer m = VkHdrMetadataEXT.calloc(1, stack);
            m.get(0).sType$Default();
            m.get(0).displayPrimaryRed().set(0.640f, 0.330f);
            m.get(0).displayPrimaryGreen().set(0.300f, 0.600f);
            m.get(0).displayPrimaryBlue().set(0.150f, 0.060f);
            m.get(0).whitePoint().set(0.3127f, 0.3290f);
            m.get(0).maxLuminance(peak);
            m.get(0).minLuminance(0.0f);
            m.get(0).maxContentLightLevel(peak);
            m.get(0).maxFrameAverageLightLevel(white);
            EXTHdrMetadata.vkSetHdrMetadataEXT(device.vk(), stack.longs(swapchain), m);
            Log.info(
                    "gfx",
                    "vulkan: HDR metadata sent (peak " + peak + " nits, white " + white + ")");
        }
    }

    /** The swapchain image all black (the bars around a picture of another proportion). */
    private static void clearBlack(VkCommandBuffer c, long image) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            VkClearColorValue black = VkClearColorValue.calloc(stack);
            black.float32(0, 0f).float32(1, 0f).float32(2, 0f).float32(3, 1f);
            VkImageSubresourceRange range =
                    VkImageSubresourceRange.calloc(stack)
                            .aspectMask(VK_IMAGE_ASPECT_COLOR_BIT)
                            .baseMipLevel(0)
                            .levelCount(1)
                            .baseArrayLayer(0)
                            .layerCount(1);
            vkCmdClearColorImage(c, image, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, black, range);
        }
    }

    /**
     * Each rebuild waits for the GPU to go idle: a driver that answers SUBOPTIMAL on every present
     * would rebuild every frame, and before, nothing in the log showed it.
     */
    private void rebuilt(String why) {
        long now = System.nanoTime();
        if (rebuilds++ == 0) {
            firstRebuildAt = now;
        }
        if (rebuilds <= FREE_REBUILD_LINES || Integer.bitCount(rebuilds) == 1) {
            double minutes = Math.max(1e-9, (now - firstRebuildAt) / 60e9);
            Log.info(
                    "gfx",
                    String.format(
                            java.util.Locale.ROOT,
                            "vulkan: swapchain built (%s), %d in the session%s",
                            why,
                            rebuilds,
                            rebuilds > 1
                                    ? String.format(
                                            java.util.Locale.ROOT,
                                            ", %.1f per minute",
                                            (rebuilds - 1) / minutes)
                                    : ""));
        }
    }

    private boolean sizeChanged() {
        glfwGetFramebufferSize(window, sizeW, sizeH);
        return sizeW[0] != width || sizeH[0] != height;
    }

    /**
     * Builds the swapchain for the window's current size and the VSync choice. False when the
     * window has no area (minimized): nothing to present until it comes back.
     */
    private boolean recreate() {
        glfwGetFramebufferSize(window, sizeW, sizeH);
        return recreate(sizeW[0], sizeH[0]);
    }

    /**
     * {@link #recreate()} for a window of {@code windowW x windowH} (the queue thread gets the size
     * from the render thread: GLFW answers on the main thread only).
     */
    private boolean recreate(int windowW, int windowH) {
        // minimized: no area to present to, so the surface is not even asked (the query each frame
        // was most of the Vulkan frame's native time)
        if (windowW <= 0 || windowH <= 0) {
            return false;
        }
        try (MemoryStack stack = MemoryStack.stackPush()) {
            VkSurfaceCapabilitiesKHR caps = VkSurfaceCapabilitiesKHR.calloc(stack);
            int r = vkGetPhysicalDeviceSurfaceCapabilitiesKHR(device.physical(), surface, caps);
            if (r != VK_SUCCESS) {
                // a minimized window with the display off or the session locked: some drivers
                // refuse to describe its surface. Nothing to present now; the next frame retries.
                if (!capsRefused) {
                    capsRefused = true;
                    Log.warn("gfx", "vulkan: the window's surface is not available (" + r + ")");
                }
                return false;
            }
            capsRefused = false;
            int w = caps.currentExtent().width();
            int h = caps.currentExtent().height();
            if (w == -1) { // 0xFFFFFFFF: the surface takes the swapchain's size
                w =
                        Math.clamp(
                                windowW,
                                caps.minImageExtent().width(),
                                caps.maxImageExtent().width());
                h =
                        Math.clamp(
                                windowH,
                                caps.minImageExtent().height(),
                                caps.maxImageExtent().height());
            }
            if (w <= 0 || h <= 0) {
                return false;
            }
            vkDeviceWaitIdle(device.vk());
            int count =
                    SteinVkOptions.SWAPCHAIN_IMAGES > 0
                            ? Math.max(caps.minImageCount(), SteinVkOptions.SWAPCHAIN_IMAGES)
                            : caps.minImageCount() + 1;
            if (caps.maxImageCount() > 0) {
                count = Math.min(count, caps.maxImageCount());
            }
            int mode = presentMode(stack);
            if (mode != modeLogged) {
                modeLogged = mode;
                Log.info(
                        "gfx",
                        "vulkan: present mode "
                                + modeName(mode)
                                + " (vsync "
                                + vsyncName(vsync)
                                + ", "
                                + count
                                + " images)");
            }
            format = surfaceFormat(stack);
            if (format == VK_FORMAT_UNDEFINED) {
                throw new IllegalStateException("vulkan: no window format that accepts the copy");
            }
            VkSwapchainCreateInfoKHR info =
                    VkSwapchainCreateInfoKHR.calloc(stack)
                            .sType$Default()
                            .surface(surface)
                            .minImageCount(count)
                            .imageFormat(format)
                            .imageColorSpace(colorSpace)
                            .imageArrayLayers(1)
                            .imageUsage(
                                    VK_IMAGE_USAGE_TRANSFER_DST_BIT
                                            | VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT)
                            .imageSharingMode(VK_SHARING_MODE_EXCLUSIVE)
                            .preTransform(caps.currentTransform())
                            .compositeAlpha(compositeAlpha(caps.supportedCompositeAlpha()))
                            .presentMode(mode)
                            .clipped(true)
                            .oldSwapchain(swapchain);
            info.imageExtent().set(w, h);
            LongBuffer lp = stack.mallocLong(1);
            SteinVkDevice.check(vkCreateSwapchainKHR(device.vk(), info, null, lp), "swapchain");
            if (swapchain != VK_NULL_HANDLE) {
                // [presents, swapchain, semaphores...]: destroyed a few presentations later
                long[] gone = new long[2 + presentReady.length];
                gone[0] = presents;
                gone[1] = swapchain;
                System.arraycopy(presentReady, 0, gone, 2, presentReady.length);
                old.add(gone);
            }
            swapchain = lp.get(0);
            width = w;
            height = h;
            metadataFor = -1; // a new swapchain: the light levels go again
            IntBuffer n = stack.mallocInt(1);
            vkGetSwapchainImagesKHR(device.vk(), swapchain, n, null);
            LongBuffer list = stack.mallocLong(n.get(0));
            vkGetSwapchainImagesKHR(device.vk(), swapchain, n, list);
            images = new long[n.get(0)];
            presentReady = new long[n.get(0)];
            for (int i = 0; i < images.length; i++) {
                images[i] = list.get(i);
                presentReady[i] = semaphore(stack);
            }
            // the screen is RGBA8 (RGBA16F with HDR): linear when scaling only if it filters so
            blitLinear =
                    device.linearFilter(
                            hdr ? VK_FORMAT_R16G16B16A16_SFLOAT : VK_FORMAT_R8G8B8A8_UNORM);
            stale = false;
            return true;
        }
    }

    /**
     * BGRA8 or RGBA8 UNORM, like the window's OpenGL buffer (no sRGB conversion); otherwise any
     * format that accepts the blit; {@code VK_FORMAT_UNDEFINED} if none does. With HDR output on
     * and offered, R16G16B16A16_SFLOAT in scRGB (EXTENDED_SRGB_LINEAR). Sets {@link #colorSpace}
     * and {@link #hdr}, and tells {@link SteinHdr} whether the window offers scRGB.
     */
    private int surfaceFormat(MemoryStack stack) {
        IntBuffer n = stack.mallocInt(1);
        vkGetPhysicalDeviceSurfaceFormatsKHR(device.physical(), surface, n, null);
        VkSurfaceFormatKHR.Buffer list = VkSurfaceFormatKHR.malloc(n.get(0), stack);
        vkGetPhysicalDeviceSurfaceFormatsKHR(device.physical(), surface, n, list);
        VkFormatProperties fp = VkFormatProperties.calloc(stack);
        boolean scRgb = false;
        for (VkSurfaceFormatKHR f : list) {
            if (SteinVkInstance.colorSpaces
                    && f.colorSpace() == VK_COLOR_SPACE_EXTENDED_SRGB_LINEAR_EXT
                    && f.format() == VK_FORMAT_R16G16B16A16_SFLOAT) {
                vkGetPhysicalDeviceFormatProperties(device.physical(), f.format(), fp);
                scRgb = (fp.optimalTilingFeatures() & VK_FORMAT_FEATURE_BLIT_DST_BIT) != 0;
            }
        }
        SteinHdr.surfaceSupports(scRgb);
        hdr = scRgb && SteinHdr.active();
        if (hdr) {
            colorSpace = VK_COLOR_SPACE_EXTENDED_SRGB_LINEAR_EXT;
            return VK_FORMAT_R16G16B16A16_SFLOAT;
        }
        colorSpace = 0; // SRGB_NONLINEAR, as the window's OpenGL buffer
        int fallback = VK_FORMAT_UNDEFINED;
        for (VkSurfaceFormatKHR f : list) {
            vkGetPhysicalDeviceFormatProperties(device.physical(), f.format(), fp);
            if ((fp.optimalTilingFeatures() & VK_FORMAT_FEATURE_BLIT_DST_BIT) == 0) {
                continue;
            }
            if (f.colorSpace() == 0
                    && (f.format() == VK_FORMAT_B8G8R8A8_UNORM
                            || f.format() == VK_FORMAT_R8G8B8A8_UNORM)) {
                return f.format();
            }
            if (fallback == VK_FORMAT_UNDEFINED) {
                fallback = f.format();
            }
        }
        return fallback;
    }

    private IntBuffer presentModes(MemoryStack stack) {
        IntBuffer n = stack.mallocInt(1);
        vkGetPhysicalDeviceSurfacePresentModesKHR(device.physical(), surface, n, null);
        IntBuffer modes = stack.mallocInt(n.get(0));
        vkGetPhysicalDeviceSurfacePresentModesKHR(device.physical(), surface, n, modes);
        return modes;
    }

    private static boolean has(IntBuffer modes, int mode) {
        for (int i = 0; i < modes.capacity(); i++) {
            if (modes.get(i) == mode) {
                return true;
            }
        }
        return false;
    }

    private int presentMode(MemoryStack stack) {
        IntBuffer modes = presentModes(stack);
        // no tearing, the newest frame replaces the waiting one
        if ((vsync == VSYNC_FAST || vsync == VSYNC_OFF && SteinVkOptions.MAILBOX)
                && has(modes, VK_PRESENT_MODE_MAILBOX_KHR)) {
            return VK_PRESENT_MODE_MAILBOX_KHR;
        }
        if (vsync != VSYNC_OFF) {
            return LATENCY_FIX && has(modes, VK_PRESENT_MODE_FIFO_RELAXED_KHR)
                    ? VK_PRESENT_MODE_FIFO_RELAXED_KHR
                    : VK_PRESENT_MODE_FIFO_KHR;
        }
        if (has(modes, VK_PRESENT_MODE_IMMEDIATE_KHR)) {
            return VK_PRESENT_MODE_IMMEDIATE_KHR;
        }
        return has(modes, VK_PRESENT_MODE_MAILBOX_KHR)
                ? VK_PRESENT_MODE_MAILBOX_KHR
                : VK_PRESENT_MODE_FIFO_KHR; // the only one every driver has
    }

    private static String vsyncName(int vsync) {
        return vsync == VSYNC_FAST ? "fast" : vsync == VSYNC_ON ? "on" : "off";
    }

    private static String modeName(int mode) {
        return switch (mode) {
            case VK_PRESENT_MODE_IMMEDIATE_KHR -> "IMMEDIATE";
            case VK_PRESENT_MODE_MAILBOX_KHR -> "MAILBOX";
            case VK_PRESENT_MODE_FIFO_RELAXED_KHR -> "FIFO_RELAXED";
            default -> "FIFO";
        };
    }

    private static int compositeAlpha(int supported) {
        if ((supported & VK_COMPOSITE_ALPHA_OPAQUE_BIT_KHR) != 0) {
            return VK_COMPOSITE_ALPHA_OPAQUE_BIT_KHR;
        }
        return Integer.lowestOneBit(supported);
    }

    private long semaphore(MemoryStack stack) {
        LongBuffer lp = stack.mallocLong(1);
        SteinVkDevice.check(
                vkCreateSemaphore(
                        device.vk(), VkSemaphoreCreateInfo.calloc(stack).sType$Default(), null, lp),
                "semaphore");
        return lp.get(0);
    }

    private void destroyOld(long[] gone) {
        for (int i = 2; i < gone.length; i++) {
            vkDestroySemaphore(device.vk(), gone[i], null);
        }
        vkDestroySwapchainKHR(device.vk(), gone[1], null);
    }

    /** With the device idle (its {@code destroy}) and the queue thread stopped. */
    void destroy() {
        if (blitPool != VK_NULL_HANDLE) {
            vkDestroyCommandPool(device.vk(), blitPool, null);
            blitPool = VK_NULL_HANDLE;
        }
        while (!old.isEmpty()) {
            destroyOld(old.poll());
        }
        for (long s : presentReady) {
            vkDestroySemaphore(device.vk(), s, null);
        }
        presentReady = new long[0];
        for (long s : acquired) {
            vkDestroySemaphore(device.vk(), s, null);
        }
        if (swapchain != VK_NULL_HANDLE) {
            vkDestroySwapchainKHR(device.vk(), swapchain, null);
            swapchain = VK_NULL_HANDLE;
        }
    }
}
