/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.gfx;

import dev.xavier.stein.bridge.engine.NameStyle;

import net.minecraft.util.ChatComponentText;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.IChatComponent;

/**
 * Per entity, the last text of its label and the assemblies of the passes: a table of slots (open
 * addressing by the entity's identity) that drops the entities that stopped appearing in the name
 * drain.
 */
final class SteinLabelSlots {

    /** Drains without appearing after which a slot is dropped when the table is rebuilt. */
    private static final int STALE_DRAINS = 128;

    /**
     * A label text (the name or the scoreboard line) of the entity: the String, the width and the
     * assemblies of the passes.
     */
    static final class Text {
        String s;
        Object font;
        boolean unicode;
        int gen = -1;

        /** The {@link NameStyle} version of the assemblies (their color and shadow). */
        int style;

        int width;
        boolean never;

        /**
         * The assemblies: [0] see-through, [1] normal, [2] the sneaking one (another position with
         * deadmau5), [3] the normal one's shadow (a styled label).
         */
        final Object[] entry = new Object[4];

        /** Font, flag, generation or style changed: width asked again, assemblies forgotten. */
        void reset(Object font, boolean unicode, int gen, String s) {
            this.font = font;
            this.unicode = unicode;
            this.gen = gen;
            style = NameStyle.version();
            width = SteinTextCache.stringWidth(font, s);
            entry[0] = null;
            entry[1] = null;
            entry[2] = null;
            entry[3] = null;
        }
    }

    static final class Slot {
        Object entity;
        long stamp;
        final Text name = new Text();
        final Text score = new Text();

        /** A mod's second line above the name (EntityLook.labelLine2). */
        final Text line2 = new Text();

        /**
         * The name with a mod's text before and after it (EntityLook.labelBefore/After): the last
         * parts and their concatenation, made again only when a part changes.
         */
        String decorBefore;

        String decorName;
        String decorAfter;
        String decorated;

        /** The last plain name text and formatting code, and the formatted name made of them. */
        String nameRaw;

        String nameCode;
        String nameFormatted;

        /**
         * A styled label without formatting codes ({@link NameStyle#plainText}): the last text and
         * the same without its codes, for the name and the scoreboard line.
         */
        String plainFrom;

        String plain;
        String scorePlainFrom;
        String scorePlain;
    }

    private static final boolean NAME_CACHE = SteinGfxOptions.NAME_TEXT_CACHE;
    private static final boolean NAME_CHECK = NAME_CACHE && SteinGfxOptions.NAME_TEXT_CHECK;

    private static Slot[] slots = new Slot[1024];
    private static int slotCount;
    private static long drains;

    private SteinLabelSlots() {}

    /** Start of a drain: counts it, and now and then drops the slots of entities that left. */
    static void nextDrain() {
        if ((++drains & 255) == 0) {
            rebuild(slots.length);
        }
    }

    /** The open-addressing index of the entity (identity hash, mixed). */
    private static int indexOf(Object entity, int mask) {
        return System.identityHashCode(entity) * 0x9E3779B9 >>> 7 & mask;
    }

    static Slot slot(Object entity) {
        Slot[] t = slots;
        int mask = t.length - 1;
        int i = indexOf(entity, mask);
        Slot s;
        while ((s = t[i]) != null) {
            if (s.entity == entity) {
                s.stamp = drains;
                return s;
            }
            i = i + 1 & mask;
        }
        s = new Slot();
        s.entity = entity;
        s.stamp = drains;
        t[i] = s;
        if (++slotCount * 2 > t.length) {
            rebuild(t.length * 2);
        }
        return s;
    }

    /**
     * Rebuilds the table without the entities that did not appear in the last drain (the strong
     * reference no longer holds).
     */
    private static void rebuild(int size) {
        Slot[] old = slots;
        Slot[] t = new Slot[size];
        int mask = size - 1;
        int n = 0;
        for (Slot s : old) {
            if (s != null && drains - s.stamp < STALE_DRAINS) {
                int i = indexOf(s.entity, mask);
                while (t[i] != null) {
                    i = i + 1 & mask;
                }
                t[i] = s;
                n++;
            }
        }
        slots = t;
        slotCount = n;
    }

    /** Whether {@code -Dsteinbridge.gfx.nameTextCheck=true} is on (for the report). */
    static boolean checkingNames() {
        return NAME_CHECK;
    }

    /**
     * {@code component.getFormattedText()} for the entity's name, as the same String object as the
     * last frame when the text did not change: then {@link #text} keeps the entry by identity,
     * without comparing the characters, and nothing is allocated.
     *
     * <p>Only for a ChatComponentText (the exact class) without siblings — what the game's
     * getDisplayName and a mod's plain text give. Its iterator yields only the component itself, so
     * getFormattedText is exactly its style's formatting code, the text and the reset code; both
     * are still asked of the component every frame and compared with the last ones, so any change
     * (team prefix, a mod's new text, style) builds the String again. Anything else goes through
     * getFormattedText as before.
     */
    static String formatted(Slot slot, Object component) {
        IChatComponent c = (IChatComponent) component;
        if (!NAME_CACHE || c.getClass() != ChatComponentText.class || !c.getSiblings().isEmpty()) {
            return c.getFormattedText();
        }
        String code = c.getChatStyle().getFormattingCode();
        String raw = c.getUnformattedTextForChat();
        if (code == null || raw == null) {
            return c.getFormattedText();
        }
        String s = slot.nameFormatted;
        if (s == null
                || !(raw == slot.nameRaw || raw.equals(slot.nameRaw))
                || !(code == slot.nameCode || code.equals(slot.nameCode))) {
            s = code + raw + EnumChatFormatting.RESET;
            slot.nameRaw = raw;
            slot.nameCode = code;
            slot.nameFormatted = s;
        }
        if (NAME_CHECK) {
            if (s.equals(c.getFormattedText())) {
                SteinLabelStats.nameSame++;
            } else {
                SteinLabelStats.nameDifferent++;
            }
        }
        return s;
    }

    /**
     * The text {@code s} at entry {@code t}: the same object, or an equal one, keeps the width and
     * assemblies.
     */
    static Text text(Text t, String s, Object font, boolean unicode) {
        int gen = SteinTextCache.generation();
        int style = NameStyle.version();
        if (t.s != s) {
            if (t.s == null
                    || t.gen != gen
                    || t.style != style
                    || t.font != font
                    || t.unicode != unicode
                    || !t.s.equals(s)) {
                t.reset(font, unicode, gen, s);
                t.never = !SteinTextCache.cacheable(s);
            }
            t.s = s;
        } else if (t.gen != gen || t.style != style || t.font != font || t.unicode != unicode) {
            t.reset(font, unicode, gen, s);
        }
        return t;
    }

    /**
     * The name between a mod's {@code before} and {@code after} (either may be null), kept per
     * entity: concatenated again only when a part changes (equal Strings compare without
     * allocating).
     */
    static String decorated(Slot slot, String before, String name, String after) {
        if (slot == null) {
            return join(before, name, after);
        }
        if (!same(before, slot.decorBefore)
                || !same(name, slot.decorName)
                || !same(after, slot.decorAfter)
                || slot.decorated == null) {
            slot.decorBefore = before;
            slot.decorName = name;
            slot.decorAfter = after;
            slot.decorated = join(before, name, after);
        }
        return slot.decorated;
    }

    private static boolean same(String a, String b) {
        return a == b || a != null && a.equals(b);
    }

    private static String join(String before, String name, String after) {
        StringBuilder b = new StringBuilder(name.length() + 16);
        if (before != null) {
            b.append(before).append("\u00a7r");
        }
        b.append(name);
        if (after != null) {
            b.append("\u00a7r").append(after);
        }
        return b.toString();
    }

    /**
     * The name without its formatting codes, kept per entity: the codes are stripped again only
     * when the text changes (an equal String compares without allocating).
     */
    static String plainName(Slot slot, String s) {
        if (s != slot.plainFrom && !s.equals(slot.plainFrom)) {
            slot.plain = EnumChatFormatting.getTextWithoutFormattingCodes(s);
            slot.plainFrom = s;
        }
        return slot.plain;
    }

    /** The same for the scoreboard line below a player's name. */
    static String plainScore(Slot slot, String s) {
        if (s != slot.scorePlainFrom && !s.equals(slot.scorePlainFrom)) {
            slot.scorePlain = EnumChatFormatting.getTextWithoutFormattingCodes(s);
            slot.scorePlainFrom = s;
        }
        return slot.scorePlain;
    }

    /**
     * The assembly stored at {@code which} (0 see-through, 1 normal, 2 sneaking, 3 the shadow) at
     * (x, y), with the pass's input color (white, or the style's text color; alpha 0x20 for
     * see-through and sneaking; the shadow's darkened color), resident; null if not. For each
     * {@code which} the position depends only on the text (width, deadmau5) and the color only on
     * the style: the stored one is valid as long as the text and the style are the same.
     */
    static Object entry(Text t, int which, float x, float y) {
        if (t.never) {
            return null;
        }
        Object e = t.entry[which];
        if (e == null || !SteinTextCache.resident(e)) {
            boolean shadow = which == 3;
            float r = 1f;
            float g = 1f;
            float b = 1f;
            if (shadow) {
                r = NameStyle.shadowR();
                g = NameStyle.shadowG();
                b = NameStyle.shadowB();
            } else if (NameStyle.custom()) {
                r = NameStyle.textR();
                g = NameStyle.textG();
                b = NameStyle.textB();
            }
            e =
                    SteinTextCache.residentEntry(
                            t.font,
                            t.s,
                            t.unicode,
                            shadow,
                            x,
                            y,
                            r,
                            g,
                            b,
                            which == 1 || shadow ? 1f : SteinNameLabels.ALPHA_THROUGH);
            t.entry[which] = e;
        }
        return e;
    }
}
