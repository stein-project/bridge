/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.bridge.lens;

import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.resources.I18n;

import java.util.List;

/**
 * The "Mouse Wheel" button of the game's Controls screen (Normal, Inverted, Off), next to the
 * game's own mouse options. It sits in the free half of the last row of those options, so the key
 * list below does not move.
 */
final class WheelButton {

    /** Far from the game's ids on that screen (the options' ordinals, 200 and 201). */
    private static final int ID = 0x5713;

    private static final int MODES = 3;

    private WheelButton() {}

    /** After the Controls screen built its buttons: adds ours beside the last mouse option. */
    static void add(GuiScreen screen, List<Object> buttons, LensConfig config) {
        int left = screen.field_146294_l / 2 - 155;
        GuiButton last = null;
        for (Object o : buttons) {
            GuiButton b = (GuiButton) o;
            // the mouse options are the top rows; Done and Reset sit at the bottom of the screen
            if (b.field_146128_h == left
                    && b.field_146129_i < screen.field_146295_m / 2
                    && (last == null || b.field_146129_i > last.field_146129_i)) {
                last = b;
            }
        }
        if (last == null) {
            return;
        }
        int x = left + 160;
        int y = last.field_146129_i;
        for (Object o : buttons) {
            GuiButton b = (GuiButton) o;
            if (b.field_146128_h == x && b.field_146129_i == y) {
                return; // the half is taken (another version of the screen): no button
            }
        }
        buttons.add(new GuiButton(ID, x, y, 150, 20, label(config.scrollWheel)));
    }

    /** True when the click was on our button; the mode moves to the next one. */
    static boolean clicked(Object button, LensConfig config) {
        if (!(button instanceof GuiButton) || ((GuiButton) button).field_146127_k != ID) {
            return false;
        }
        config.scrollWheel = (config.scrollWheel + 1) % MODES;
        ((GuiButton) button).field_146126_j = label(config.scrollWheel);
        return true;
    }

    private static String label(int mode) {
        return I18n.func_135052_a("steinlens.scrollWheel")
                + ": "
                + I18n.func_135052_a("steinlens.scrollWheel." + mode);
    }
}
