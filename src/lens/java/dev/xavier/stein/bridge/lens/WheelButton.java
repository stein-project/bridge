/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.bridge.lens;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.resources.I18n;

import java.util.List;

/**
 * The "Mouse Wheel" button of the game's Controls screen (Normal, Inverted, Off), next to the
 * game's own mouse options. It sits in the free half of the last row of those options, so the key
 * list below does not move.
 *
 * <p>The button handles its own click (as the video options do): the screen's actionPerformed never
 * sees it. With the Stein Loader installed, the Lens is not told about the screen's button clicks,
 * so a mode changed there never moved.
 */
final class WheelButton extends GuiButton {

    /** Far from the game's ids on that screen (the options' ordinals, 200 and 201). */
    private static final int ID = 0x5713;

    private static final int MODES = 3;

    private final LensConfig config;
    private final Runnable changed;

    private WheelButton(int x, int y, LensConfig config, Runnable changed) {
        super(ID, x, y, 150, 20, label(config.scrollWheel));
        this.config = config;
        this.changed = changed;
    }

    /**
     * After the Controls screen built its buttons: adds ours beside the last mouse option. {@code
     * changed} saves and applies the options after each click.
     */
    static void add(GuiScreen screen, List<Object> buttons, LensConfig config, Runnable changed) {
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
        buttons.add(new WheelButton(x, y, config, changed));
    }

    /**
     * A click on the button moves the mode to the next one. It answers false, so the screen neither
     * plays the click sound a second time nor passes the button to its actionPerformed.
     */
    @Override
    public boolean func_146116_c(Minecraft mc, int mouseX, int mouseY) {
        if (!super.func_146116_c(mc, mouseX, mouseY)) {
            return false;
        }
        this.func_146113_a(mc.func_147118_V());
        config.scrollWheel = (config.scrollWheel + 1) % MODES;
        this.field_146126_j = label(config.scrollWheel);
        changed.run();
        return false;
    }

    private static String label(int mode) {
        return I18n.func_135052_a("steinlens.scrollWheel")
                + ": "
                + I18n.func_135052_a("steinlens.scrollWheel." + mode);
    }
}
