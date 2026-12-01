/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.bridge.hooks;

import dev.xavier.stein.bridge.SteinBridge;
import dev.xavier.stein.bridge.bench.BenchZones;
import dev.xavier.stein.bridge.engine.FrameTime;
import dev.xavier.stein.bridge.engine.LoadingScreen;
import dev.xavier.stein.bridge.showcase.Showcase;
import dev.xavier.stein.gfx.SteinDevice;
import dev.xavier.stein.gfx.SteinGfxOptions;
import dev.xavier.stein.gfx.SteinRenderScale;
import dev.xavier.stein.gfx.game.SteinGameGl;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiIngame;
import net.minecraft.client.gui.GuiNewChat;
import net.minecraft.client.gui.GuiOverlayDebug;
import net.minecraft.client.gui.GuiPlayerTabOverlay;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.gui.inventory.GuiContainerCreative;
import net.minecraft.client.gui.inventory.GuiInventory;
import net.minecraft.client.network.NetworkPlayerInfo;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.inventory.Slot;
import net.minecraft.network.play.server.S02PacketChat;
import net.minecraft.scoreboard.ScoreObjective;
import net.minecraft.scoreboard.Scoreboard;
import net.minecraft.util.IChatComponent;

import org.lwjgl.opengl.GL11;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The screens and the HUD side of {@link GameHooks}: the overlay, the open screen, chat, the F3
 * lines, the main menu branding, the Tab list and the inventory's effects list. The bodies of the
 * {@code GameHooks} entry points live here.
 *
 * <p>{@code GameHooks} forces this class to initialise from its own static initializer.
 */
final class GameHooksHud {

    /** Fixed lines on the right side of F3: Java, memory (2), blank, CPU, blank, screen, GL (2). */
    private static final int DEBUG_SYSTEM_LINES = 9;

    /** Height of a line of the main menu branding, in GUI pixels. */
    private static final int MENU_LINE_HEIGHT = 10;

    private GameHooksHud() {}

    /** Forces this class to initialise: {@code GameHooks} calls it from its static initializer. */
    static void init() {}

    /**
     * In place of GuiIngame.renderGameOverlay(pt) in updateCameraAndRender. With the HUD hidden
     * only the 2D projection is set up (EntityRenderer.setupOverlayRendering, which in 1.8.9 is
     * what renderGameOverlay itself calls): without it, a screen opened afterwards would draw with
     * the world projection, and would not show up.
     */
    static void gameOverlay(Object gui, float partialTicks) {
        // the video settings' showcase shows a landscape, not the player's game: no HUD over it
        if (!GameHooks.hideHud && !Showcase.active()) {
            ((GuiIngame) gui).renderGameOverlay(partialTicks);
            return;
        }
        Minecraft.getMinecraft().entityRenderer.setupOverlayRendering();
    }

    /** After GuiIngame.renderGameOverlay (avo.a), in updateCameraAndRender. */
    static void overlay() {
        if (GameHooks.hideHud || Showcase.active()) {
            VanillaHud.endFrame();
            return;
        }
        if (GameHooks.SINK != null) {
            BenchZones.begin(BenchZones.MODS_HUD);
            try {
                GameHooks.SINK.overlay(GameHooksRender.partialTicks());
            } catch (Throwable e) {
                GameHooks.fail("overlay", e);
            }
            BenchZones.end(BenchZones.MODS_HUD);
        }
        VanillaHud.endFrame(); // the side scoreboard's objective belongs to this frame only
    }

    /** In place of currentScreen.drawScreen(x, y, pt) in updateCameraAndRender. */
    static void drawScreen(Object screen, int mouseX, int mouseY, float partialTicks) {
        boolean skip = false;
        if (GameHooks.SINK != null) {
            BenchZones.begin(BenchZones.MODS_SCREEN);
            try {
                skip = GameHooks.SINK.screenDrawPre(screen, mouseX, mouseY, partialTicks);
            } catch (Throwable e) {
                GameHooks.fail("beforeDrawScreen", e);
            }
            BenchZones.end(BenchZones.MODS_SCREEN);
        }
        if (!skip) {
            ((GuiScreen) screen).drawScreen(mouseX, mouseY, partialTicks);
        }
        if (screen instanceof GuiInventory || screen instanceof GuiContainerCreative) {
            // Stein's mark, where the loading screen has it
            LoadingScreen.inventoryLogo(
                    new ScaledResolution(Minecraft.getMinecraft()).getScaleFactor());
        }
        if (GameHooks.SINK != null) {
            // the zone sums both halves of the frame's screen events
            BenchZones.begin(BenchZones.MODS_SCREEN);
            try {
                GameHooks.SINK.afterDrawScreen(screen, mouseX, mouseY, partialTicks);
            } catch (Throwable e) {
                GameHooks.fail("afterDrawScreen", e);
            }
            BenchZones.end(BenchZones.MODS_SCREEN);
        }
    }

    /** In place of handleMouseInput() in GuiScreen.handleInput: the listener can keep the event. */
    static void handleMouseInput(Object screen) {
        if (GameHooks.SINK != null) {
            try {
                if (GameHooks.SINK.guiMouseInput(screen)) {
                    return;
                }
            } catch (Throwable e) {
                GameHooks.fail("guiMouseInput", e);
            }
        }
        ((GuiScreen) screen).handleMouseInput();
        if (HookWanted.screenPost && GameHooks.SINK != null) {
            try {
                GameHooks.SINK.guiMouseInputPost(screen);
            } catch (Throwable e) {
                GameHooks.fail("guiMouseInputPost", e);
            }
        }
    }

    /** In place of printChatMessage(msg) in handleChat (S02PacketChat, types 0 and 1). */
    static void printChat(Object chatGui, Object message) {
        Object msg = message;
        if (GameHooks.SINK != null) {
            try {
                msg = GameHooks.SINK.chatReceived(message, chatType);
            } catch (Throwable e) {
                GameHooks.fail("chat", e);
                msg = message;
            }
            if (msg == null) {
                return;
            }
        }
        ((GuiNewChat) chatGui).printChatMessage((IChatComponent) msg);
    }

    /**
     * In place of getDebugInfoRight() in GuiOverlayDebug.renderDebugInfoRight: the SteinBridge (and
     * the listener) come after the system lines and before the targeted block's.
     */
    @SuppressWarnings("unchecked")
    static Object debugInfoRight(Object overlay) {
        List<String> lines = ((GuiOverlayDebug) overlay).getDebugInfoRight();
        if (SteinGfxOptions.VULKAN) {
            // the game's version line is GL_VERSION, which with Vulkan starts with an OpenGL
            // version for mods that read it as a number ("3.0 (Vulkan 1.3.0)"): F3 shows only the
            // API in use
            int i = lines.indexOf(SteinGameGl.glGetString(GL11.GL_VERSION));
            if (i >= 0) {
                lines.set(i, SteinDevice.get().caps().backend);
            }
        }
        List<String> ours = new ArrayList<>();
        ours.add("");
        ours.add(SteinBridge.NAME + " v" + SteinBridge.VERSION);
        ours.add(SteinGfxOptions.describe());
        ours.add(SteinRenderScale.describe());

        ours.add(FrameTime.describe());
        if (GameHooks.SINK != null) {
            try {
                GameHooks.SINK.debugInfoRight(ours);
            } catch (Throwable e) {
                GameHooks.fail("debugInfoRight", e);
            }
        }
        lines.addAll(Math.min(DEBUG_SYSTEM_LINES, lines.size()), ours);
        return lines;
    }

    /**
     * In place of the drawString calls in GuiMainMenu.drawScreen: the "Minecraft 1.8.9" line (x =
     * 2, at the foot of the screen) becomes the version block in the bottom left corner: the game,
     * the SteinBridge and whatever the listener adds —, from top to bottom up to where it was. The
     * others (copyright) stay the same.
     */
    static void mainMenuString(Object gui, Object font, Object text, int x, int y, int color) {
        if (x != 2 || !(text instanceof String s) || !s.startsWith("Minecraft")) {
            ((Gui) gui).drawString((FontRenderer) font, (String) text, x, y, color);
            return;
        }
        List<String> lines = new ArrayList<>();
        lines.add(s);
        lines.add(SteinBridge.NAME + " v" + SteinBridge.VERSION);
        if (GameHooks.SINK != null) {
            try {
                GameHooks.SINK.mainMenuBranding(lines);
            } catch (Throwable e) {
                GameHooks.fail("mainMenuBranding", e);
            }
        }
        int top = y - MENU_LINE_HEIGHT * (lines.size() - 1);
        for (int i = 0; i < lines.size(); i++) {
            ((Gui) gui)
                    .drawString(
                            (FontRenderer) font,
                            lines.get(i),
                            x,
                            top + MENU_LINE_HEIGHT * i,
                            color);
        }
    }

    /**
     * In place of initGui() in GuiScreen.setWorldAndResolution: after it, the listener can add
     * buttons to the screen. Applies to every screen, including when the window is resized.
     */
    @SuppressWarnings("unchecked")
    static void initGui(Object screen) {
        GuiScreen guiScreen = (GuiScreen) screen;
        if (HookWanted.screenInitPre && GameHooks.SINK != null) {
            try {
                GameHooks.SINK.screenInitPre(screen);
            } catch (Throwable e) {
                GameHooks.fail("screenInitPre", e);
            }
        }
        guiScreen.initGui();
        if (GameHooks.SINK != null) {
            try {
                Object buttons = guiScreen.buttonList;
                GameHooks.SINK.guiInit(screen, (List<Object>) buttons);
            } catch (Throwable e) {
                GameHooks.fail("guiInit", e);
            }
        }
    }

    /**
     * In place of actionPerformed(button) in GuiScreen.mouseClicked: the listener sees the click
     * before the screen and can keep it (the buttons it placed itself).
     */
    static void actionPerformed(Object screen, Object button) {
        if (GameHooks.SINK != null) {
            try {
                if (GameHooks.SINK.guiAction(screen, button)) {
                    return;
                }
            } catch (Throwable e) {
                GameHooks.fail("guiAction", e);
            }
        }
        ((GuiScreen) screen).actionPerformed((GuiButton) button);
        if (HookWanted.screenPost && GameHooks.SINK != null) {
            try {
                GameHooks.SINK.guiActionPost(screen, button);
            } catch (Throwable e) {
                GameHooks.fail("guiActionPost", e);
            }
        }
    }

    /** The background in GuiScreen.drawWorldBackground: before (true skips it). */
    static boolean backgroundPre(Object screen) {
        if (HookWanted.screenBackground && GameHooks.SINK != null) {
            try {
                return GameHooks.SINK.screenBackground(screen, false);
            } catch (Throwable e) {
                GameHooks.fail("screenBackground", e);
            }
        }
        return false;
    }

    /** The background's after. */
    static void backgroundPost(Object screen) {
        if (HookWanted.screenBackground && GameHooks.SINK != null) {
            try {
                GameHooks.SINK.screenBackground(screen, true);
            } catch (Throwable e) {
                GameHooks.fail("screenBackground", e);
            }
        }
    }

    /** In place of drawGradientRect in GuiScreen.drawWorldBackground (in a world). */
    static void backgroundGradient(
            Object screen, int left, int top, int right, int bottom, int from, int to) {
        if (backgroundPre(screen)) {
            return;
        }
        ((Gui) screen).drawGradientRect(left, top, right, bottom, from, to);
        backgroundPost(screen);
    }

    /** In place of drawBackground(tint) in GuiScreen.drawWorldBackground (no world: the dirt). */
    static void backgroundDirt(Object screen, int tint) {
        if (backgroundPre(screen)) {
            return;
        }
        ((GuiScreen) screen).drawBackground(tint);
        backgroundPost(screen);
    }

    /** In place of drawHoveringText in GuiScreen.renderToolTip (an item's tooltip). */
    @SuppressWarnings("unchecked")
    static void itemTooltip(Object screen, Object lines, int x, int y) {
        tooltipDraw(screen, null, (List<String>) lines, x, y);
    }

    /** Draws a tooltip through the listeners (stack null: a text tooltip). */
    static void tooltipDraw(Object screen, Object stack, List<String> lines, int x, int y) {
        if (HookWanted.tooltipDraw && GameHooks.SINK != null) {
            try {
                if (GameHooks.SINK.tooltipDraw(stack, lines, x, y, false)) {
                    return;
                }
            } catch (Throwable e) {
                GameHooks.fail("tooltipDraw", e);
            }
            ((GuiScreen) screen).drawHoveringText(lines, x, y);
            try {
                GameHooks.SINK.tooltipDraw(stack, lines, x, y, true);
            } catch (Throwable e) {
                GameHooks.fail("tooltipDraw", e);
            }
            return;
        }
        ((GuiScreen) screen).drawHoveringText(lines, x, y);
    }

    private static volatile boolean hideInventoryEffects;

    /** Removes the inventory's effects list (and the screen's sideways shift). */
    static void setInventoryEffectsHidden(boolean hide) {
        hideInventoryEffects = hide;
    }

    /**
     * In place of getActivePotionEffects() in InventoryEffectRenderer (updateActivePotionEffects):
     * empty list = centered inventory without the effects list beside it.
     */
    static Object inventoryEffects(Object player) {
        if (hideInventoryEffects) {
            return Collections.emptyList();
        }
        return ((EntityLivingBase) player).getActivePotionEffects();
    }

    /**
     * A mod drew its own crosshair in the previous frame (Hud.replaceCrosshair): the game's stays
     * out of this one. One frame and no more, so a mod that stops calling (turned off, suspended by
     * the server, failed) gives the game's crosshair back by itself on the next frame.
     */
    private static boolean crosshairReplaced;

    /** What the game's showCrosshair answered in this frame. */
    private static boolean crosshairAllowed;

    /** Leaves the game's crosshair out of the next frame. Game thread. */
    static void replaceCrosshair() {
        crosshairReplaced = true;
    }

    /**
     * Whether the game draws its crosshair in this frame, mods aside: not with the F3 screen, and
     * in spectator only over an entity or a container (GuiIngame.showCrosshair).
     */
    static boolean crosshairAllowed() {
        return crosshairAllowed;
    }

    /**
     * In place of showCrosshair() in GuiIngame.renderGameOverlay: the game's answer is kept for the
     * mods, and the game's crosshair is left out when a mod drew its own in the previous frame.
     */
    static boolean crosshair(Object gui) {
        boolean replaced = crosshairReplaced;
        crosshairReplaced = false;
        boolean shown = ((GuiIngame) gui).showCrosshair();
        crosshairAllowed = shown;
        if (shown && !replaced && HudParts.wanted() && HudParts.crosshairPre()) {
            return false;
        }
        return shown && !replaced;
    }

    /**
     * The number of the slot under the mouse on the open inventory screen, or -1 (no inventory
     * screen, outside the slots).
     */
    static int hoveredSlot(Object screen) {
        if (!(screen instanceof GuiContainer container)) {
            return -1;
        }
        Slot slot = container.theSlot;
        return slot == null ? -1 : slot.slotNumber;
    }

    /**
     * In place of GuiPlayerTabOverlay.renderPlayerlist, inside renderGameOverlay: whoever listens
     * can draw the Tab list its own way (the Stein HUD). With nobody drawing, the game's goes out
     * as usual.
     */
    static void playerList(Object overlay, int width, Object scoreboard, Object objective) {
        if (GameHooks.SINK != null) {
            try {
                if (GameHooks.SINK.playerList(overlay, width, scoreboard, objective)) {
                    return;
                }
            } catch (Throwable e) {
                GameHooks.fail("playerList", e);
            }
        }
        if (HudParts.wanted()) {
            HudParts.size(null);
            int w = HudParts.width;
            if (HudParts.pre(HudParts.PLAYER_LIST, 0, 10, w, HudParts.height / 2)) {
                return;
            }
            ((GuiPlayerTabOverlay) overlay)
                    .renderPlayerlist(width, (Scoreboard) scoreboard, (ScoreObjective) objective);
            HudParts.post(HudParts.PLAYER_LIST, 0, 10, w, HudParts.height / 2);
            return;
        }
        ((GuiPlayerTabOverlay) overlay)
                .renderPlayerlist(width, (Scoreboard) scoreboard, (ScoreObjective) objective);
    }

    /** In place of renderPortal in renderGameOverlay: a HUD part like the others. */
    static void portal(Object gui, float timeInPortal, Object resolution) {
        if (HudParts.wanted()) {
            HudParts.size(resolution);
            int w = HudParts.width;
            int h = HudParts.height;
            if (HudParts.pre(HudParts.PORTAL, 0, 0, w, h)) {
                return;
            }
            ((GuiIngame) gui).renderPortal(timeInPortal, (ScaledResolution) resolution);
            HudParts.post(HudParts.PORTAL, 0, 0, w, h);
            return;
        }
        ((GuiIngame) gui).renderPortal(timeInPortal, (ScaledResolution) resolution);
    }

    /** In place of the F3 screen's renderDebugInfo in renderGameOverlay. */
    static void debugScreen(Object overlay, Object resolution) {
        if (HudParts.wanted()) {
            HudParts.size(resolution);
            int w = HudParts.width;
            int h = HudParts.height;
            if (HudParts.pre(HudParts.DEBUG, 0, 0, w, h)) {
                return;
            }
            ((GuiOverlayDebug) overlay).renderDebugInfo((ScaledResolution) resolution);
            HudParts.post(HudParts.DEBUG, 0, 0, w, h);
            return;
        }
        ((GuiOverlayDebug) overlay).renderDebugInfo((ScaledResolution) resolution);
    }

    /** In place of call() in GuiOverlayDebug.renderDebugInfoLeft: the left lines of F3. */
    @SuppressWarnings("unchecked")
    static Object debugInfoLeft(Object overlay) {
        List<String> lines = ((GuiOverlayDebug) overlay).call();
        if (HookWanted.debugLeft && GameHooks.SINK != null) {
            try {
                GameHooks.SINK.debugInfoLeft(lines);
            } catch (Throwable e) {
                GameHooks.fail("debugInfoLeft", e);
            }
        }
        return lines;
    }

    /**
     * The chat packet's type (S02PacketChat.getType in handleChat), kept for {@link #printChat}.
     */
    private static int chatType;

    /** In place of S02PacketChat.getType in NetHandlerPlayClient.handleChat. */
    static byte chatType(Object packet) {
        byte t = ((S02PacketChat) packet).getType();
        chatType = t;
        return t;
    }

    /**
     * In place of setRecordPlaying(component, false) in handleChat: a type 2 message (the action
     * bar) goes through the listeners like the chat's.
     */
    static void actionBar(Object gui, Object message, boolean playing) {
        Object msg = message;
        if (GameHooks.SINK != null) {
            try {
                msg = GameHooks.SINK.chatReceived(message, 2);
            } catch (Throwable e) {
                GameHooks.fail("chatReceived", e);
                msg = message;
            }
            if (msg == null) {
                return;
            }
        }
        ((GuiIngame) gui).setRecordPlaying((IChatComponent) msg, playing);
    }

    private static final TitleText TITLE = new TitleText();

    /** In place of displayTitle in NetHandlerPlayClient.handleTitle (S45PacketTitle). */
    static void title(Object gui, Object title, Object subtitle, int in, int stay, int out) {
        if (HookWanted.title && GameHooks.SINK != null) {
            TitleText t = TITLE;
            t.title = (String) title;
            t.subtitle = (String) subtitle;
            t.fadeIn = in;
            t.stay = stay;
            t.fadeOut = out;
            try {
                if (GameHooks.SINK.titleReceived(t)) {
                    return;
                }
                ((GuiIngame) gui).displayTitle(t.title, t.subtitle, t.fadeIn, t.stay, t.fadeOut);
                return;
            } catch (Throwable e) {
                GameHooks.fail("titleReceived", e);
            }
        }
        ((GuiIngame) gui).displayTitle((String) title, (String) subtitle, in, stay, out);
    }

    /**
     * In place of getPlayerName(info) in GuiPlayerTabOverlay.renderPlayerlist: the name in the Tab,
     * which the listener can change.
     */
    static Object playerListName(Object overlay, Object info) {
        String name = ((GuiPlayerTabOverlay) overlay).getPlayerName((NetworkPlayerInfo) info);
        if (GameHooks.SINK != null) {
            try {
                String n = GameHooks.SINK.playerListName(info, name);
                if (n != null) {
                    return n;
                }
            } catch (Throwable e) {
                GameHooks.fail("playerListName", e);
            }
        }
        return name;
    }
}
