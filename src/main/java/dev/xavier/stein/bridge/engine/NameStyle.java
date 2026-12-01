/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.bridge.engine;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.scoreboard.Team;

import java.nio.ByteOrder;

/**
 * The look of the name labels above heads, set by a mod through the Loader API: the background
 * (color, padding, rounded corners, or none), the text (shadow, color, the formatting codes left
 * out), the size and the height, and whether the player's own label shows in third person.
 *
 * <p>It only changes the picture. Who gets a label is still the game's question (canRenderName:
 * sneaking, invisible, teams, the GUI hidden with F1, riding) and so is the distance (64 blocks, 32
 * sneaking); the own label, when asked for, follows the same rules a teammate's would.
 *
 * <p><b>Slots.</b> Slot 0 is the style of every label ({@link #set}); slots 1 to {@link #SLOTS}-1
 * are styles a mod gives to some entities only ({@link #define}, chosen per entity by its {@code
 * EntityLook}). The label being drawn selects its slot ({@link #select}) and every getter below
 * reads the selected one; each slot's {@link #version} is unique across slots, so the caches keyed
 * by it (templates, backgrounds, texts) keep one entry per style instead of being thrown away when
 * two styles alternate.
 *
 * <p>While a label's style stays the game's look ({@link #custom} false) it goes the way it always
 * went: the direct label of Stein GFX ({@code SteinNameLabels}) with its caches, or the game's own
 * code. A custom style goes through the same direct label (Vulkan and OpenGL), and through the same
 * game calls when the direct label cannot be used. Every value the labels read per frame is
 * computed here, when the style is set, so the drawing reads fields and allocates nothing.
 *
 * <p>Game thread only: the setters are called between frames, never while the entities draw.
 */
public final class NameStyle {

    /** The game's background: color(0, 0, 0, 0.25F) in the WorldRenderer, 63 in alpha. */
    public static final int VANILLA_BACKGROUND = (int) (0.25F * 255F) << 24;

    /** The largest corner radius, in label pixels (the game's label is 9 pixels high). */
    public static final int MAX_RADIUS = 6;

    /** The largest padding, in label pixels, on each side. */
    public static final int MAX_PADDING = 8;

    /** Style slots: 0 is the global one, the rest are per-entity styles. */
    public static final int SLOTS = 16;

    /** One style with every value the labels read. */
    private static final class Values {
        boolean custom;
        int version;

        boolean background = true;
        int backgroundArgb = VANILLA_BACKGROUND;
        int paddingX;
        int paddingY;
        int radius;
        boolean shadow;
        int textRgb = 0xFFFFFF;
        boolean plainText;
        float scale = 1.0F;
        float offset;

        // What the labels read: the background color as bytes r, g, b, a in memory order (as the
        // WorldRenderer stores it), the input colors of the text passes as renderString puts them
        // in the GlStateManager, and the shadow's (the game's darkening of the same color).
        int backgroundBytes = memoryColor(VANILLA_BACKGROUND);
        int backgroundR;
        int backgroundG;
        int backgroundB;
        int backgroundA = VANILLA_BACKGROUND >>> 24;
        float textR = 1.0F;
        float textG = 1.0F;
        float textB = 1.0F;
        float shadowR;
        float shadowG;
        float shadowB;
    }

    private static final Values[] VALUES = new Values[SLOTS];

    /** The style the label in progress is drawn with. */
    private static Values cur;

    private static int selected;

    /** Hands out the versions: unique across slots and across changes. */
    private static int versions;

    /** Whether any slot is something other than the game's look. */
    private static boolean anyCustom;

    private static boolean showOwn;

    static {
        VALUES[0] = new Values();
        VALUES[0].version = ++versions;
        cur = VALUES[0];
    }

    private NameStyle() {}

    /**
     * Sets the look of every label (slot 0). The game's look is {@code (true, VANILLA_BACKGROUND,
     * 0, 0, 0, false, 0xFFFFFF, false, 1, 0)}.
     *
     * @param background false draws no background at all
     * @param backgroundArgb the background color, alpha in the top byte
     * @param paddingX label pixels added to the left and right of the game's background
     * @param paddingY label pixels added above and below it
     * @param radius the corner radius in label pixels (0 = square, as the game)
     * @param shadow the text gets the game's drop shadow (not while sneaking, where the text is
     *     only the faint see-through pass)
     * @param textRgb the text's color where no formatting code gives one (white in the game)
     * @param plainText leaves the formatting codes out, so the whole name is {@code textRgb} (rank
     *     and team colors ignored)
     * @param scale the label's size, 1 = the game's
     * @param offsetBlocks how far above the game's height, in blocks (negative goes down)
     */
    public static void set(
            boolean background,
            int backgroundArgb,
            int paddingX,
            int paddingY,
            int radius,
            boolean shadow,
            int textRgb,
            boolean plainText,
            float scale,
            float offsetBlocks) {
        define(
                0,
                background,
                backgroundArgb,
                paddingX,
                paddingY,
                radius,
                shadow,
                textRgb,
                plainText,
                scale,
                offsetBlocks);
    }

    /**
     * Sets the style of slot {@code slot} (0 = every label; 1 to {@link #SLOTS}-1 = the labels of
     * the entities whose look names that slot). The values are those of {@link #set}.
     */
    public static void define(
            int slot,
            boolean background,
            int backgroundArgb,
            int paddingX,
            int paddingY,
            int radius,
            boolean shadow,
            int textRgb,
            boolean plainText,
            float scale,
            float offsetBlocks) {
        if (slot < 0 || slot >= SLOTS) {
            return;
        }
        paddingX = clamp(paddingX, 0, MAX_PADDING);
        paddingY = clamp(paddingY, 0, MAX_PADDING);
        radius = clamp(radius, 0, MAX_RADIUS);
        textRgb &= 0xFFFFFF;
        scale = Float.isFinite(scale) ? Math.max(0.1F, Math.min(4.0F, scale)) : 1.0F;
        offsetBlocks =
                Float.isFinite(offsetBlocks) ? Math.max(-4F, Math.min(4F, offsetBlocks)) : 0F;
        Values v = VALUES[slot];
        if (v == null) {
            v = new Values();
            VALUES[slot] = v;
        } else if (background == v.background
                && backgroundArgb == v.backgroundArgb
                && paddingX == v.paddingX
                && paddingY == v.paddingY
                && radius == v.radius
                && shadow == v.shadow
                && textRgb == v.textRgb
                && plainText == v.plainText
                && scale == v.scale
                && offsetBlocks == v.offset) {
            return;
        }
        v.background = background;
        v.backgroundArgb = backgroundArgb;
        v.paddingX = paddingX;
        v.paddingY = paddingY;
        v.radius = radius;
        v.shadow = shadow;
        v.textRgb = textRgb;
        v.plainText = plainText;
        v.scale = scale;
        v.offset = offsetBlocks;
        v.custom =
                !background
                        || backgroundArgb != VANILLA_BACKGROUND
                        || paddingX != 0
                        || paddingY != 0
                        || radius != 0
                        || shadow
                        || textRgb != 0xFFFFFF
                        || plainText
                        || scale != 1.0F
                        || offsetBlocks != 0.0F;
        v.backgroundBytes = memoryColor(backgroundArgb);
        v.backgroundR = backgroundArgb >> 16 & 255;
        v.backgroundG = backgroundArgb >> 8 & 255;
        v.backgroundB = backgroundArgb & 255;
        v.backgroundA = backgroundArgb >>> 24;
        // FontRenderer.renderString: the color with full alpha, and the shadow's darkened copy.
        int c = 0xFF000000 | textRgb;
        v.textR = (float) (c >> 16 & 255) / 255.0F;
        v.textG = (float) (c >> 8 & 255) / 255.0F;
        v.textB = (float) (c & 255) / 255.0F;
        int s = (c & 0xFCFCFC) >> 2 | c & 0xFF000000;
        v.shadowR = (float) (s >> 16 & 255) / 255.0F;
        v.shadowG = (float) (s >> 8 & 255) / 255.0F;
        v.shadowB = (float) (s & 255) / 255.0F;
        v.version = ++versions;
        boolean any = false;
        for (Values x : VALUES) {
            any |= x != null && x.custom;
        }
        anyCustom = any;
    }

    /** Back to the game's look (the own label too); the per-entity slots stay. */
    public static void reset() {
        set(true, VANILLA_BACKGROUND, 0, 0, 0, false, 0xFFFFFF, false, 1.0F, 0.0F);
        showOwn = false;
    }

    /** The player's own label in third person (the game never draws it). */
    public static void setShowOwn(boolean on) {
        showOwn = on;
    }

    /**
     * The label about to be drawn uses slot {@code slot}; an empty or invalid slot is the global
     * style. The drawing selects 0 again when it is done.
     */
    public static void select(int slot) {
        Values v = slot > 0 && slot < SLOTS ? VALUES[slot] : null;
        if (v == null) {
            cur = VALUES[0];
            selected = 0;
        } else {
            cur = v;
            selected = slot;
        }
    }

    /** The selected slot. */
    public static int selected() {
        return selected;
    }

    /** Whether any slot (the global one or a per-entity one) is other than the game's look. */
    public static boolean anyCustom() {
        return anyCustom;
    }

    private static int clamp(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }

    /** ARGB to the bytes r, g, b, a in memory order, as an int read in the native order. */
    private static int memoryColor(int argb) {
        int r = argb >> 16 & 255;
        int g = argb >> 8 & 255;
        int b = argb & 255;
        int a = argb >>> 24;
        return ByteOrder.nativeOrder() == ByteOrder.LITTLE_ENDIAN
                ? a << 24 | b << 16 | g << 8 | r
                : r << 24 | g << 16 | b << 8 | a;
    }

    // ---- what the labels read (the selected slot) ----

    /** Anything other than the game's look. */
    public static boolean custom() {
        return cur.custom;
    }

    /**
     * The selected style's version: goes up on every change and differs between slots, so what was
     * kept for another style (backgrounds, texts) is not reused.
     */
    public static int version() {
        return cur.version;
    }

    public static boolean background() {
        return cur.background;
    }

    public static int backgroundBytes() {
        return cur.backgroundBytes;
    }

    public static int backgroundR() {
        return cur.backgroundR;
    }

    public static int backgroundG() {
        return cur.backgroundG;
    }

    public static int backgroundB() {
        return cur.backgroundB;
    }

    public static int backgroundA() {
        return cur.backgroundA;
    }

    public static int paddingX() {
        return cur.paddingX;
    }

    public static int paddingY() {
        return cur.paddingY;
    }

    public static int radius() {
        return cur.radius;
    }

    public static boolean shadow() {
        return cur.shadow;
    }

    public static boolean plainText() {
        return cur.plainText;
    }

    public static float textR() {
        return cur.textR;
    }

    public static float textG() {
        return cur.textG;
    }

    public static float textB() {
        return cur.textB;
    }

    public static float shadowR() {
        return cur.shadowR;
    }

    public static float shadowG() {
        return cur.shadowG;
    }

    public static float shadowB() {
        return cur.shadowB;
    }

    /** The text's color for the FontRenderer, with alpha {@code alpha} (0x20 see-through). */
    public static int textColor(int alpha) {
        return alpha << 24 | cur.textRgb;
    }

    public static float scale() {
        return cur.scale;
    }

    public static float offset() {
        return cur.offset;
    }

    // ---- the own label ----

    /**
     * Whether the player's own label shows (asked only when the game said no): in third person, in
     * the world (not the inventory's player, drawn with the shadow turned off), with the GUI on,
     * not invisible, not ridden, and the team's rule read as a teammate would see it (never, or
     * hidden for the own team: no label).
     */
    static boolean ownShown(Entity entity) {
        if (!showOwn) {
            return false;
        }
        Minecraft mc = Minecraft.getMinecraft();
        RenderManager rm = mc.getRenderManager();
        if (entity != rm.livingPlayer
                || entity != mc.thePlayer
                || mc.gameSettings.thirdPersonView == 0
                || !rm.isRenderShadow()
                || !Minecraft.isGuiEnabled()
                || entity.isInvisibleToPlayer(mc.thePlayer)
                || entity.riddenByEntity != null) {
            return false;
        }
        Team team = ((EntityLivingBase) entity).getTeam();
        if (team == null) {
            return true;
        }
        Team.EnumVisible v = team.getNameTagVisibility();
        return v != Team.EnumVisible.NEVER && v != Team.EnumVisible.HIDE_FOR_OWN_TEAM;
    }
}
