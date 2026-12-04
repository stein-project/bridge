/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.gfx;

import dev.xavier.stein.bridge.engine.NameStyle;

import org.lwjgl.system.MemoryUtil;

/**
 * The template of each kind of direct label (standing, sneaking): the group keys of each pass and
 * the matrix-less record, learned from the first name of the kind drawn by the game's own path.
 */
final class SteinLabelTemplates {

    static final class Template {
        boolean valid;

        /** The {@link NameStyle} version it was learned with (the passes depend on the style). */
        int style;

        long bgKey;

        /**
         * The keys of the text passes without the texture (standing: see-through and normal;
         * sneaking: the single one).
         */
        final long[] textBase = new long[2];

        /**
         * The key of a style's shadow without the texture (the normal pass's state with the
         * shadow's polygon offset); -1 without a shadow.
         */
        long shadowBase = -1L;

        final long record = MemoryUtil.nmemAlloc(SteinEntityDeferred.RECORD_BYTES);
    }

    /**
     * Two per style slot ({@link NameStyle#selected}): standing and sneaking. Labels of entities
     * with different styles alternate in the same drain, so each style keeps its own.
     */
    private static final Template[] templates = new Template[NameStyle.SLOTS * 2];

    static {
        for (int i = 0; i < templates.length; i++) {
            templates[i] = new Template();
        }
    }

    private SteinLabelTemplates() {}

    /** The template of kind {@code kind} for the selected style. */
    static Template of(int kind) {
        return templates[NameStyle.selected() * 2 + kind];
    }

    /** The templates are valid again only after a name goes through the game and teaches them. */
    static void invalidate() {
        for (Template t : templates) {
            t.valid = false;
        }
    }

    /**
     * The template of kind {@code kind} from the {@code n} commitTexts recorded for a name drawn by
     * the game: standing, background plus two passes per label (one or two labels, with the
     * scoreboard line); sneaking, background and one pass. A style without a background has only
     * the passes, and a new label starts where the see-through pass comes back; a style's shadow is
     * a pass of its own between the two (the normal state with a polygon offset: SteinLabelTail).
     * Otherwise (something of the name through another path, another format), nothing changes.
     */
    static void learn(int kind, int n) {
        boolean shadow = kind != SteinNameLabels.SNEAK && NameStyle.custom() && NameStyle.shadow();
        int passes = kind == SteinNameLabels.SNEAK ? 1 : shadow ? 3 : 2;
        boolean bare = NameStyle.custom() && !NameStyle.background();
        if (n < (bare ? 0 : 1) + passes) {
            return;
        }
        long bg = -1L;
        long[] base = {-1L, -1L, -1L};
        long rec0 = SteinEntityDeferred.probeRecord(0);
        int phase = -1;
        long prevBase = 0L;
        for (int i = 0; i < n; i++) {
            long key = SteinEntityDeferred.probeKey(i);
            if (!sameTemplate(rec0, SteinEntityDeferred.probeRecord(i))) {
                return;
            }
            if (SteinEntityDeferred.probeBackground(i)) {
                if (bare) {
                    return;
                }
                if (phase >= 0 && phase != passes) {
                    return; // previous label incomplete
                }
                if (bg != -1L && bg != key) {
                    return;
                }
                bg = key;
                phase = 0;
                continue;
            }
            if (phase < 0) {
                if (!bare) {
                    return; // text before the background
                }
                phase = 0;
            }
            long b = SteinEntityDeferred.textKeyBase(key);
            if (phase == 0 || b != prevBase) {
                if (bare && phase == passes) {
                    phase = 0; // the next label (the name after the scoreboard line)
                }
                phase++;
                if (phase > passes) {
                    return;
                }
                if (base[phase - 1] == -1L) {
                    base[phase - 1] = b;
                } else if (base[phase - 1] != b) {
                    return;
                }
            }
            prevBase = b;
        }
        long normal = shadow ? base[2] : base[1];
        if (phase != passes
                || kind == SteinNameLabels.LABEL && base[0] == normal
                || shadow && base[1] == normal) {
            return;
        }
        Template t = of(kind);
        t.style = NameStyle.version();
        t.bgKey = bg;
        t.textBase[0] = base[0];
        t.textBase[1] = normal;
        t.shadowBase = shadow ? base[1] : -1L;
        MemoryUtil.memCopy(rec0, t.record, SteinEntityDeferred.RECORD_BYTES);
        t.valid = true;
        SteinLabelStats.learned++;
    }

    /**
     * The records are from the same template: everything equal except the matrix (0..47) and the
     * lightmap (96..103).
     */
    private static boolean sameTemplate(long a, long b) {
        for (int i = 48; i < SteinEntityDeferred.RECORD_BYTES; i += 8) {
            if (i == SteinEntityDeferred.RECORD_LIGHT) {
                continue;
            }
            if (MemoryUtil.memGetLong(a + i) != MemoryUtil.memGetLong(b + i)) {
                return false;
            }
        }
        return true;
    }
}
