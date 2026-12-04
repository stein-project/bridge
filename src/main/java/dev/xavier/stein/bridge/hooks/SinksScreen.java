/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.bridge.hooks;

import java.util.List;

/** {@link Sinks}' screen, chat, tooltip and HUD points (see {@link SinksBase} for the rules). */
abstract class SinksScreen extends SinksBase {

    SinksScreen(List<HookSink> sinks) {
        super(sinks);
    }

    @Override
    public void overlay(float partialTicks) {
        for (int i = 0; i < sinks.length; i++) {
            try {
                sinks[i].overlay(partialTicks);
            } catch (Throwable e) {
                fail(i, "overlay", e);
            }
        }
    }

    @Override
    public void beforeDrawScreen(Object screen, int mouseX, int mouseY, float partialTicks) {
        for (int i = 0; i < sinks.length; i++) {
            try {
                sinks[i].beforeDrawScreen(screen, mouseX, mouseY, partialTicks);
            } catch (Throwable e) {
                fail(i, "beforeDrawScreen", e);
            }
        }
    }

    @Override
    public void afterDrawScreen(Object screen, int mouseX, int mouseY, float partialTicks) {
        for (int i = 0; i < sinks.length; i++) {
            try {
                sinks[i].afterDrawScreen(screen, mouseX, mouseY, partialTicks);
            } catch (Throwable e) {
                fail(i, "afterDrawScreen", e);
            }
        }
    }

    @Override
    public boolean guiMouseInput(Object screen) {
        for (int i = 0; i < sinks.length; i++) {
            try {
                if (sinks[i].guiMouseInput(screen)) {
                    return true;
                }
            } catch (Throwable e) {
                fail(i, "guiMouseInput", e);
            }
        }
        return false;
    }

    @Override
    public Object chatLine(Object message, int id) {
        for (int i = 0; i < sinks.length && message != null; i++) {
            try {
                message = sinks[i].chatLine(message, id);
            } catch (Throwable e) {
                fail(i, "chatLine", e);
            }
        }
        return message;
    }

    @Override
    public void chatRowDrawn(Object message, int x, int y, int width, int alpha) {
        for (int i = 0; i < sinks.length; i++) {
            try {
                sinks[i].chatRowDrawn(message, x, y, width, alpha);
            } catch (Throwable e) {
                fail(i, "chatRowDrawn", e);
            }
        }
    }

    @Override
    public boolean guiKey(Object screen, char c, int key) {
        for (int i = 0; i < sinks.length; i++) {
            try {
                if (sinks[i].guiKey(screen, c, key)) {
                    return true;
                }
            } catch (Throwable e) {
                fail(i, "guiKey", e);
            }
        }
        return false;
    }

    @Override
    public boolean chatClick(Object screen, Object component) {
        for (int i = 0; i < sinks.length; i++) {
            try {
                if (sinks[i].chatClick(screen, component)) {
                    return true;
                }
            } catch (Throwable e) {
                fail(i, "chatClick", e);
            }
        }
        return false;
    }

    @Override
    public void debugInfoRight(List<String> lines) {
        for (int i = 0; i < sinks.length; i++) {
            try {
                sinks[i].debugInfoRight(lines);
            } catch (Throwable e) {
                fail(i, "debugInfoRight", e);
            }
        }
    }

    @Override
    public void mainMenuBranding(List<String> lines) {
        for (int i = 0; i < sinks.length; i++) {
            try {
                sinks[i].mainMenuBranding(lines);
            } catch (Throwable e) {
                fail(i, "mainMenuBranding", e);
            }
        }
    }

    @Override
    public void guiInit(Object screen, List<Object> buttons) {
        for (int i = 0; i < sinks.length; i++) {
            try {
                sinks[i].guiInit(screen, buttons);
            } catch (Throwable e) {
                fail(i, "guiInit", e);
            }
        }
    }

    @Override
    public boolean guiAction(Object screen, Object button) {
        for (int i = 0; i < sinks.length; i++) {
            try {
                if (sinks[i].guiAction(screen, button)) {
                    return true;
                }
            } catch (Throwable e) {
                fail(i, "guiAction", e);
            }
        }
        return false;
    }

    @Override
    public boolean playerList(Object overlay, int width, Object scoreboard, Object objective) {
        for (int i = 0; i < sinks.length; i++) {
            try {
                if (sinks[i].playerList(overlay, width, scoreboard, objective)) {
                    return true;
                }
            } catch (Throwable e) {
                fail(i, "playerList", e);
            }
        }
        return false;
    }

    @Override
    public String playerListName(Object playerInfo, String name) {
        for (int i = 0; i < sinks.length; i++) {
            try {
                name = sinks[i].playerListName(playerInfo, name);
            } catch (Throwable e) {
                fail(i, "playerListName", e);
            }
        }
        return name;
    }

    @Override
    public String sendChat(String message) {
        for (int i = 0; i < sinks.length && message != null; i++) {
            try {
                message = sinks[i].sendChat(message);
            } catch (Throwable e) {
                fail(i, "sendChat", e);
            }
        }
        return message;
    }

    @Override
    public Object screenOpen(Object current, Object screen) {
        for (int i = 0; i < sinks.length; i++) {
            try {
                screen = sinks[i].screenOpen(current, screen);
            } catch (Throwable e) {
                fail(i, "screenOpen", e);
            }
            if (screen == KEEP_SCREEN) {
                return KEEP_SCREEN; // the current screen stays: the next ones do not hear it
            }
        }
        return screen;
    }

    @Override
    public void screenInitPre(Object screen) {
        for (int i = 0; i < sinks.length; i++) {
            try {
                sinks[i].screenInitPre(screen);
            } catch (Throwable e) {
                fail(i, "screenInitPre", e);
            }
        }
    }

    @Override
    public boolean screenDrawPre(Object screen, int mouseX, int mouseY, float partialTicks) {
        for (int i = 0; i < sinks.length; i++) {
            try {
                if (sinks[i].screenDrawPre(screen, mouseX, mouseY, partialTicks)) {
                    return true;
                }
            } catch (Throwable e) {
                fail(i, "screenDrawPre", e);
            }
        }
        return false;
    }

    @Override
    public void guiKeyPost(Object screen, char c, int key) {
        for (int i = 0; i < sinks.length; i++) {
            try {
                sinks[i].guiKeyPost(screen, c, key);
            } catch (Throwable e) {
                fail(i, "guiKeyPost", e);
            }
        }
    }

    @Override
    public void guiMouseInputPost(Object screen) {
        for (int i = 0; i < sinks.length; i++) {
            try {
                sinks[i].guiMouseInputPost(screen);
            } catch (Throwable e) {
                fail(i, "guiMouseInputPost", e);
            }
        }
    }

    @Override
    public void guiActionPost(Object screen, Object button) {
        for (int i = 0; i < sinks.length; i++) {
            try {
                sinks[i].guiActionPost(screen, button);
            } catch (Throwable e) {
                fail(i, "guiActionPost", e);
            }
        }
    }

    @Override
    public boolean screenBackground(Object screen, boolean post) {
        for (int i = 0; i < sinks.length; i++) {
            try {
                if (sinks[i].screenBackground(screen, post) && !post) {
                    return true;
                }
            } catch (Throwable e) {
                fail(i, "screenBackground", e);
            }
        }
        return false;
    }

    @Override
    public void tooltip(Object stack, List<String> lines, boolean advanced) {
        for (int i = 0; i < sinks.length; i++) {
            try {
                sinks[i].tooltip(stack, lines, advanced);
            } catch (Throwable e) {
                fail(i, "tooltip", e);
            }
        }
    }

    @Override
    public boolean tooltipDraw(Object stack, List<String> lines, int x, int y, boolean post) {
        for (int i = 0; i < sinks.length; i++) {
            try {
                if (sinks[i].tooltipDraw(stack, lines, x, y, post) && !post) {
                    return true;
                }
            } catch (Throwable e) {
                fail(i, "tooltipDraw", e);
            }
        }
        return false;
    }

    @Override
    public void debugInfoLeft(List<String> lines) {
        for (int i = 0; i < sinks.length; i++) {
            try {
                sinks[i].debugInfoLeft(lines);
            } catch (Throwable e) {
                fail(i, "debugInfoLeft", e);
            }
        }
    }

    @Override
    public boolean hudElement(
            int part, boolean post, int x, int y, int width, int height, float partialTicks) {
        for (int i = 0; i < sinks.length; i++) {
            try {
                if (sinks[i].hudElement(part, post, x, y, width, height, partialTicks) && !post) {
                    return true;
                }
            } catch (Throwable e) {
                fail(i, "hudElement", e);
            }
        }
        return false;
    }

    @Override
    public Object chatReceived(Object message, int type) {
        for (int i = 0; i < sinks.length && message != null; i++) {
            try {
                message = sinks[i].chatReceived(message, type);
            } catch (Throwable e) {
                fail(i, "chatReceived", e);
            }
        }
        return message;
    }

    @Override
    public boolean titleReceived(TitleText title) {
        for (int i = 0; i < sinks.length; i++) {
            try {
                if (sinks[i].titleReceived(title)) {
                    return true;
                }
            } catch (Throwable e) {
                fail(i, "titleReceived", e);
            }
        }
        return false;
    }
}
