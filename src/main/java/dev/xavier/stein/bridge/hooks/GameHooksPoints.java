/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.bridge.hooks;

/**
 * The patcher's points added for the typed events and the draw descriptions (patcher/redirects-
 * mods.tsv): world layers, item looks, frame values, and the world, input, screen, HUD and camera
 * points. Each is a one-line delegate to the class of its area ({@link GameHooksWorld}, {@link
 * GameHooksInput}, {@link GameHooksHud}, {@link GameHooksCamera}, {@link GameHooksDraw}, {@link
 * WorldLayers}, {@link ItemLooks}, {@link FrameLook}); the listener and the error log stay in
 * {@link GameHooks}. Split from GameHooks only for size; the patcher rules and the
 * rewritten-targets table name this class.
 */
public final class GameHooksPoints {

    private GameHooksPoints() {}

    // ---- world layers, item looks and frame values (GameHooksDraw) ----

    /** See {@link WorldLayers#terrainSetup}. */
    public static void layerTerrainSetup() {
        WorldLayers.terrainSetup();
    }

    /** See {@link WorldLayers#afterSky}. */
    public static void layerAfterSky() {
        WorldLayers.afterSky();
    }

    /** See {@link WorldLayers#afterBlockLayer}. */
    public static void layerAfterBlockLayer() {
        WorldLayers.afterBlockLayer();
    }

    /** See {@link WorldLayers#afterEntities}. */
    public static void layerAfterEntities() {
        WorldLayers.afterEntities();
    }

    /** See {@link WorldLayers#beforeClear}. */
    public static void layerBeforeClear() {
        WorldLayers.beforeClear();
    }

    /** See {@link WorldLayers#afterHand}. */
    public static void layerAfterHand() {
        WorldLayers.afterHand();
    }

    /** See {@link GameHooksDraw#itemModelGui}. */
    public static Object itemModelGui(Object mesher, Object stack) {
        return GameHooksDraw.itemModelGui(mesher, stack);
    }

    /** See {@link GameHooksDraw#itemModelGround}. */
    public static Object itemModelGround(Object mesher, Object stack) {
        return GameHooksDraw.itemModelGround(mesher, stack);
    }

    /** See {@link GameHooksDraw#itemForEntity}. */
    public static void itemForEntity(Object renderItem, Object stack, Object entity, Object type) {
        GameHooksDraw.itemForEntity(renderItem, stack, entity, type);
    }

    /** See {@link ItemLooks#hasEffect}. */
    public static boolean itemHasEffect(Object stack) {
        return ItemLooks.hasEffect(stack);
    }

    /** See {@link FrameLook#skyColor}. */
    public static Object skyColor(Object world, Object entity, float partialTicks) {
        return FrameLook.skyColor(world, entity, partialTicks);
    }

    /** See {@link FrameLook#afterFogColor}. */
    public static void afterFogColor() {
        FrameLook.afterFogColor();
    }

    /** See {@link GameHooksDraw#blockHighlight}. */
    public static void blockHighlight(
            Object renderGlobal, Object player, Object hit, int pass, float partialTicks) {
        GameHooksDraw.blockHighlight(renderGlobal, player, hit, pass, partialTicks);
    }

    /** See {@link GameHooksDraw#highlightColor}. */
    public static void highlightColor(float r, float g, float b, float a) {
        GameHooksDraw.highlightColor(r, g, b, a);
    }

    /** See {@link GameHooksDraw#highlightWidth}. */
    public static void highlightWidth(float width) {
        GameHooksDraw.highlightWidth(width);
    }

    // ---- the points added for the typed events (HookWanted; patcher/redirects-mods.tsv) ----

    /** See {@link GameHooksWorld#worldChanged}. */
    public static void worldChanged() {
        GameHooksWorld.worldChanged();
    }

    /** See {@link GameHooksWorld#chunkFilled}. */
    public static void chunkFilled(Object chunk, boolean full) {
        GameHooksWorld.chunkFilled(chunk, full);
    }

    /** See {@link GameHooksWorld#chunkUnload}. */
    public static void chunkUnload(Object chunk) {
        GameHooksWorld.chunkUnload(chunk);
    }

    /** See {@link GameHooksWorld#addEffect}. */
    public static void addEffect(Object renderer, Object particle) {
        GameHooksWorld.addEffect(renderer, particle);
    }

    /** See {@link GameHooksInput#packetIn}. */
    public static boolean packetIn(Object packet, Object handler) {
        return GameHooksInput.packetIn(packet, handler);
    }

    /** See {@link GameHooksInput#packetOut}. */
    public static void packetOut(Object manager, Object packet) {
        GameHooksInput.packetOut(manager, packet);
    }

    /** See {@link GameHooksInput#clickBlock}. */
    public static boolean clickBlock(Object controller, Object pos, Object face) {
        return GameHooksInput.clickBlock(controller, pos, face);
    }

    /** See {@link GameHooksCamera#renderInfoUpdated}. */
    public static void renderInfoUpdated() {
        GameHooksCamera.renderInfoUpdated();
    }

    /** See {@link GameHooksCamera#renderViewCached}. */
    public static void renderViewCached(Object manager) {
        GameHooksCamera.renderViewCached(manager);
    }

    /** See {@link GameHooksInput#damageBlock}. */
    public static boolean damageBlock(Object controller, Object pos, Object face) {
        return GameHooksInput.damageBlock(controller, pos, face);
    }

    /** See {@link GameHooksInput#rightClickBlock}. */
    public static boolean rightClickBlock(
            Object controller,
            Object player,
            Object world,
            Object stack,
            Object pos,
            Object face,
            Object hit) {
        return GameHooksInput.rightClickBlock(controller, player, world, stack, pos, face, hit);
    }

    /** See {@link GameHooksInput#useItem}. */
    public static boolean useItem(Object controller, Object player, Object world, Object stack) {
        return GameHooksInput.useItem(controller, player, world, stack);
    }

    /** See {@link GameHooksInput#hotbarSync}. */
    public static void hotbarSync() {
        GameHooksInput.hotbarSync();
    }

    /** See {@link GameHooksInput#movementInput}. */
    public static void movementInput() {
        GameHooksInput.movementInput();
    }

    /** See {@link GameHooksInput#livingUpdate}. */
    public static void livingUpdate(Object entity) {
        GameHooksInput.livingUpdate(entity);
    }

    /** See {@link GameHooksInput#playerMove}. */
    public static void playerMove() {
        GameHooksInput.playerMove();
    }

    /** See {@link GameHooksInput#hitSlowdown}: bits, 1 keeps the sprint, 2 keeps the speed. */
    public static int hitSlowdown() {
        return GameHooksInput.hitSlowdown();
    }

    /** See {@link GameHooksInput#displayScreen}. */
    public static void displayScreen(Object mc, Object screen) {
        GameHooksInput.displayScreen(mc, screen);
    }

    /** See {@link GameHooksInput#tooltip}. */
    public static Object tooltip(Object stack, Object player, boolean advanced) {
        return GameHooksInput.tooltip(stack, player, advanced);
    }

    /** See {@link GameHooksHud#itemTooltip}. */
    public static void itemTooltip(Object screen, Object lines, int x, int y) {
        GameHooksHud.itemTooltip(screen, lines, x, y);
    }

    /** See {@link GameHooksHud#textTooltip}. */
    public static void textTooltip(Object screen, Object lines, int x, int y) {
        GameHooksHud.textTooltip(screen, lines, x, y);
    }

    /** See {@link GameHooksHud#backgroundGradient}. */
    public static void backgroundGradient(
            Object screen, int left, int top, int right, int bottom, int from, int to) {
        GameHooksHud.backgroundGradient(screen, left, top, right, bottom, from, to);
    }

    /** See {@link GameHooksHud#backgroundDirt}. */
    public static void backgroundDirt(Object screen, int tint) {
        GameHooksHud.backgroundDirt(screen, tint);
    }

    /** See {@link GameHooksHud#portal}. */
    public static void portal(Object gui, float timeInPortal, Object resolution) {
        GameHooksHud.portal(gui, timeInPortal, resolution);
    }

    /** See {@link GameHooksHud#debugScreen}. */
    public static void debugScreen(Object overlay, Object resolution) {
        GameHooksHud.debugScreen(overlay, resolution);
    }

    /** See {@link GameHooksHud#debugInfoLeft}. */
    public static Object debugInfoLeft(Object overlay) {
        return GameHooksHud.debugInfoLeft(overlay);
    }

    /** See {@link GameHooksHud#chatType}. */
    public static byte chatType(Object packet) {
        return GameHooksHud.chatType(packet);
    }

    /** See {@link GameHooksHud#actionBar}. */
    public static void actionBar(Object gui, Object message, boolean playing) {
        GameHooksHud.actionBar(gui, message, playing);
    }

    /** See {@link GameHooksHud#title}. */
    public static void title(Object gui, Object title, Object subtitle, int in, int stay, int out) {
        GameHooksHud.title(gui, title, subtitle, in, stay, out);
    }

    /** See {@link GameHooksCamera#orientCamera}. */
    public static void orientCamera(Object renderer, float partialTicks) {
        GameHooksCamera.orientCamera(renderer, partialTicks);
    }

    /** See {@link GameHooksCamera#hurtCamera}. */
    public static void hurtCamera(Object renderer, float partialTicks) {
        GameHooksCamera.hurtCamera(renderer, partialTicks);
    }

    /** See {@link GameHooksCamera#hurtRoll}. */
    public static float hurtRoll(float angle) {
        return GameHooksCamera.hurtRoll(angle);
    }

    /** See {@link GameHooksCamera#viewBobbing}. */
    public static void viewBobbing(Object renderer, float partialTicks) {
        GameHooksCamera.viewBobbing(renderer, partialTicks);
    }

    /** See {@link HudParts}: the pumpkin overlay, around the Bridge's own drawing of it. */
    public static boolean pumpkinPre(Object resolution) {
        if (!HudParts.wanted()) {
            return false;
        }
        HudParts.size(resolution);
        return HudParts.pre(HudParts.PUMPKIN, 0, 0, HudParts.width, HudParts.height);
    }

    /** See {@link #pumpkinPre}. */
    public static void pumpkinPost() {
        if (HudParts.wanted()) {
            HudParts.post(HudParts.PUMPKIN, 0, 0, HudParts.width, HudParts.height);
        }
    }
}
