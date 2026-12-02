/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.bridge.hooks;

import dev.xavier.stein.bridge.bench.Bench;
import dev.xavier.stein.bridge.bench.BenchZones;
import dev.xavier.stein.bridge.core.Log;
import dev.xavier.stein.bridge.engine.FrameTime;
import dev.xavier.stein.bridge.engine.LoadingScreen;
import dev.xavier.stein.bridge.showcase.Showcase;
import dev.xavier.stein.gfx.SteinGfxSelfTest;

import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.ServiceConfigurationError;
import java.util.ServiceLoader;

/**
 * Fixed points in the game through which the events pass — the places where mods most often need to
 * act (patcher/redirects-mods.tsv).
 *
 * <p>Each hook hands the event to a {@link HookSink}, if there is one on the classpath (the Stein
 * Loader). Without it, each hook goes straight to what the game would do: nothing changes.
 *
 * <p>Two bridge services that the Loader API exposes also live here: removing the effects list from
 * the inventory and the fraction of the current tick.
 *
 * <p>This class is the stable face the patcher and the Loader call: the method names and
 * descriptors are frozen. The lifecycle and input hooks are implemented here; the rest delegate to
 * {@link GameHooksHud} (screens and HUD), {@link GameHooksRender} (camera, atlas, models), {@link
 * GameHooksNet} (player actions, packets), {@link GameHooksEntity} (hidden and ghost entities,
 * health) and {@link GameHooksChat} (chat messages and rows, screen keys), each holding the
 * obfuscated handles of its area.
 */
public final class GameHooks {

    static final HookSink SINK = load();

    static {
        // The obfuscated handles of every area are resolved here, as one static block once did.
        GameHooksHud.init();
        GameHooksRender.init();
        GameHooksNet.init();
        GameHooksEntity.init();
    }

    /** -Dsteinbridge.hooks.debug=true: logs every key the game handles. */
    static final boolean DEBUG = HookOptions.DEBUG;

    private static boolean keyEvent;
    private static boolean mouseEvent;
    private static int failures;

    private GameHooks() {}

    /**
     * All the listeners on the classpath (ServiceLoader): the bridge's own, with the visual
     * options, and the Stein Loader's when it is installed. One that fails to load does not take
     * the others down with it.
     */
    private static HookSink load() {
        List<HookSink> found = new ArrayList<>();
        try {
            Iterator<HookSink> it = ServiceLoader.load(HookSink.class).iterator();
            while (it.hasNext()) {
                try {
                    HookSink s = it.next();
                    Log.info("hooks", "game events to " + s.getClass().getName());
                    found.add(s);
                } catch (ServiceConfigurationError | LinkageError e) {
                    Log.error("hooks", "a listener failed to load, the game goes on without it", e);
                }
            }
        } catch (ServiceConfigurationError | LinkageError e) {
            Log.error("hooks", "listener failed to load, the game goes on without it", e);
        }
        // A dispatcher (the Stein Loader) that accepts becomes the only listener, with the others
        // (the Lens) handed to it: it calls them through the same dispatcher as the mods, at a
        // fixed priority, so the order between them is defined (D23).
        for (HookSink s : found) {
            if (s instanceof HookDispatcher d) {
                List<HookSink> others = new ArrayList<>(found);
                others.remove(s);
                try {
                    if (d.adopt(others.toArray(new HookSink[0]))) {
                        Log.info("hooks", "every listener through " + s.getClass().getName());
                        return d;
                    }
                } catch (Throwable e) {
                    Log.error("hooks", "the dispatcher failed to take the listeners", e);
                }
            }
        }
        return found.isEmpty() ? null : found.size() == 1 ? found.get(0) : new Sinks(found);
    }

    static void fail(String event, Throwable e) {
        if (failures++ < Sinks.MAX_REPORTED_FAILURES) {
            Log.error("hooks", "listener error in " + event, e);
        }
    }

    // ---- hooks (patcher/redirects-mods.tsv) ----

    /** Before startGame (ave.am), in Minecraft.run. */
    public static void beforeStartGame() {
        LoadingScreen.startupBegin();
        if (SINK != null) {
            try {
                SINK.beforeStartGame();
            } catch (Throwable e) {
                fail("beforeStartGame", e);
            }
        }
    }

    /** After startGame. */
    public static void afterStartGame() {
        LoadingScreen.startupEnd();
        SteinGfxSelfTest.runIfRequested();
        if (SINK != null) {
            try {
                SINK.afterStartGame();
            } catch (Throwable e) {
                fail("afterStartGame", e);
            }
        }
    }

    /** Before each runTick (ave.s), in runGameLoop. */
    public static void tickStart() {
        if (HookWanted.tickStart && SINK != null) {
            try {
                SINK.tickStart();
            } catch (Throwable e) {
                fail("tickStart", e);
            }
        }
    }

    /** Before each updateCameraAndRender (bfk.a(FJ)V), in runGameLoop. */
    public static void frameStart() {
        if (HookWanted.frameStart && SINK != null) {
            try {
                SINK.frameStart();
            } catch (Throwable e) {
                fail("frameStart", e);
            }
        }
    }

    /** After each runTick (ave.s), in runGameLoop. */
    public static void tickEnd() {
        FrameTime.ticked();
        GameHooksWorld.follow();
        Showcase.tick();
        if (SINK != null) {
            BenchZones.begin(BenchZones.MODS_TICK);
            try {
                SINK.tickEnd();
            } catch (Throwable e) {
                fail("tickEnd", e);
            }
            BenchZones.end(BenchZones.MODS_TICK);
        }
        // the benchmark's camera and route, after the mods (only with -Dsteinbridge.bench)
        Bench.tick();
    }

    /** At the end of Display.update, every frame (org.lwjgl.opengl.Display). */
    public static void frameEnd() {
        GameHooksEntity.endDrawnEntities();
        EntityLooks.frameEnd();
        ItemLooks.frameEnd();
        FrameLook.frameEnd();
        if (SINK != null) {
            try {
                SINK.frameEnd();
            } catch (Throwable e) {
                fail("frameEnd", e);
            }
        }
    }

    /**
     * In place of Keyboard.next() in runTick's keyboard loop. The loop calls next() at the end of
     * each handled event, so the previous event is announced before fetching the next one.
     */
    public static boolean keyboardNext() {
        if (keyEvent) {
            keyEvent = false;
            try {
                SINK.keyInput();
            } catch (Throwable e) {
                fail("keyInput", e);
            }
        }
        boolean next = Keyboard.next();
        // A key a listener takes before the game never reaches the loop's body (nor the "after").
        while (next && HookWanted.keyPre && SINK != null && keyPre()) {
            next = Keyboard.next();
        }
        keyEvent = next && SINK != null;
        if (DEBUG && next) {
            Log.info(
                    "hooks",
                    "key "
                            + Keyboard.getEventKey()
                            + (Keyboard.getEventKeyState() ? " down" : " up"));
        }
        return next;
    }

    private static boolean keyPre() {
        try {
            return SINK.keyInputPre();
        } catch (Throwable e) {
            fail("keyInputPre", e);
            return false;
        }
    }

    private static boolean mousePre() {
        try {
            return SINK.mouseInputPre();
        } catch (Throwable e) {
            fail("mouseInputPre", e);
            return false;
        }
    }

    /** Likewise for runTick's mouse loop (MouseInputEvent). */
    public static boolean mouseNext() {
        if (mouseEvent) {
            mouseEvent = false;
            try {
                SINK.mouseInput();
            } catch (Throwable e) {
                fail("mouseInput", e);
            }
        }
        boolean next = Mouse.next();
        while (next && HookWanted.mousePre && SINK != null && mousePre()) {
            next = Mouse.next();
        }
        mouseEvent = next && SINK != null;
        if (DEBUG && next && Mouse.getEventButton() >= 0) {
            Log.info(
                    "hooks",
                    "mouse "
                            + Mouse.getEventButton()
                            + (Mouse.getEventButtonState() ? " down" : " up")
                            + " (game tick)");
        }
        return next;
    }

    /**
     * The whole HUD disappears (the game's and the mods'), even with a screen open — the game draws
     * the HUD underneath every screen, even with F1. It is what a replay uses to keep the scene
     * clean. Turned on by the Loader (Hud.setHidden).
     */
    public static volatile boolean hideHud;

    /** See {@link GameHooksHud#gameOverlay}. */
    public static void gameOverlay(Object gui, float partialTicks) throws Throwable {
        GameHooksHud.gameOverlay(gui, partialTicks);
    }

    /** See {@link GameHooksHud#overlay}. */
    public static void overlay() {
        GameHooksHud.overlay();
    }

    /** See {@link GameHooksHud#drawScreen}. */
    public static void drawScreen(Object screen, int mouseX, int mouseY, float partialTicks)
            throws Throwable {
        GameHooksHud.drawScreen(screen, mouseX, mouseY, partialTicks);
    }

    /** See {@link GameHooksHud#handleMouseInput}. */
    public static void handleMouseInput(Object screen) throws Throwable {
        GameHooksHud.handleMouseInput(screen);
    }

    /** See {@link GameHooksHud#printChat}. */
    public static void printChat(Object chatGui, Object message) throws Throwable {
        GameHooksHud.printChat(chatGui, message);
    }

    /** See {@link GameHooksChat#chatLine}. */
    public static Object chatLine(Object message, int id) {
        return GameHooksChat.chatLine(message, id);
    }

    /** See {@link GameHooksChat#chatRowDrawn}. */
    public static void chatRowDrawn(Object message, int x, int y, int width, int alpha) {
        GameHooksChat.chatRowDrawn(message, x, y, width, alpha);
    }

    /** See {@link GameHooksChat#keyTyped}. */
    public static void keyTyped(Object screen, char c, int key) {
        GameHooksChat.keyTyped(screen, c, key);
    }

    /** See {@link GameHooksChat#chatClick}. */
    public static boolean chatClick(Object screen, Object component) {
        return GameHooksChat.chatClick(screen, component);
    }

    /** After handleJoinGame (S01PacketJoinGame.processPacket), on the game thread. */
    public static void joinGame() {
        if (SINK != null) {
            try {
                SINK.joinGame();
            } catch (Throwable e) {
                fail("joinGame", e);
            }
        }
    }

    /** See {@link GameHooksHud#debugInfoRight}. */
    public static Object debugInfoRight(Object overlay) throws Throwable {
        return GameHooksHud.debugInfoRight(overlay);
    }

    /** See {@link GameHooksHud#mainMenuString}. */
    public static void mainMenuString(Object gui, Object font, Object text, int x, int y, int color)
            throws Throwable {
        GameHooksHud.mainMenuString(gui, font, text, x, y, color);
    }

    /** See {@link GameHooksHud#initGui}. */
    public static void initGui(Object screen) throws Throwable {
        GameHooksHud.initGui(screen);
    }

    /** See {@link GameHooksHud#actionPerformed}. */
    public static void actionPerformed(Object screen, Object button) throws Throwable {
        GameHooksHud.actionPerformed(screen, button);
    }

    /** See {@link GameHooksRender#fov}. */
    public static float fov(Object renderer, float partialTicks, boolean useFovSetting)
            throws Throwable {
        return GameHooksRender.fov(renderer, partialTicks, useFovSetting);
    }

    /** See {@link GameHooksRender#fovModifier}. */
    public static float fovModifier(Object player) throws Throwable {
        return GameHooksRender.fovModifier(player);
    }

    /** See {@link GameHooksRender#loadTextureAtlas}. */
    public static void loadTextureAtlas(Object map, Object resourceManager) throws Throwable {
        GameHooksRender.loadTextureAtlas(map, resourceManager);
    }

    /** See {@link GameHooksRender#spriteLocation}. */
    public static Object spriteLocation(Object map, Object location, int mip) throws Throwable {
        return GameHooksRender.spriteLocation(map, location, mip);
    }

    /** See {@link GameHooksRender#modelsReloaded}. */
    public static void modelsReloaded() {
        GameHooksRender.modelsReloaded();
    }

    /** See {@link GameHooksRender#renderWorld}. */
    public static void renderWorld() {
        GameHooksRender.renderWorld();
    }

    /** See {@link GameHooksNet#customPayload}. */
    public static void customPayload(Object packet, Object handler, Object listener)
            throws Throwable {
        GameHooksNet.customPayload(packet, handler, listener);
    }

    /** See {@link GameHooksNet#sendChat}. */
    public static void sendChat(Object player, Object message) throws Throwable {
        GameHooksNet.sendChat(player, message);
    }

    /** See {@link GameHooksNet#openChestScreen}. */
    public static void openChestScreen(Object mc, Object screen) throws Throwable {
        GameHooksNet.openChestScreen(mc, screen);
    }

    /** See {@link GameHooksNet#playSound}. */
    public static void playSound(Object manager, Object sound) throws Throwable {
        GameHooksNet.playSound(manager, sound);
    }

    /** See {@link GameHooksRender#spriteAt}. */
    public static Object spriteAt(float u, float v) {
        return GameHooksRender.spriteAt(u, v);
    }

    /**
     * Marks (or unmarks) a block for the model hook, for an unnamed source (the older API). See
     * {@link #watchBlockModel(Object, Object, boolean)}.
     */
    public static void watchBlockModel(Object block, boolean watched) {
        GameHooksRender.watchBlockModel(null, block, watched);
    }

    /**
     * Marks (or unmarks) a block for the model hook on behalf of {@code source} (compared with
     * equals: a class, a mod id): the block stays marked while any source keeps it. See {@link
     * GameHooksRender#watchBlockModel}.
     */
    public static void watchBlockModel(Object source, Object block, boolean watched) {
        GameHooksRender.watchBlockModel(source, block, watched);
    }

    /** See {@link GameHooksRender#blockModel}. */
    public static boolean blockModel(
            Object renderer,
            Object world,
            Object model,
            Object state,
            Object pos,
            Object worldRenderer)
            throws Throwable {
        return GameHooksRender.blockModel(renderer, world, model, state, pos, worldRenderer);
    }

    /** See {@link GameHooksRender#itemModel}. */
    public static Object itemModel(Object mesher, Object stack) throws Throwable {
        return GameHooksRender.itemModel(mesher, stack);
    }

    /** See {@link GameHooksRender#armorStack}. */
    public static Object armorStack(Object layer, Object entity, int slot) throws Throwable {
        return GameHooksRender.armorStack(layer, entity, slot);
    }

    /** See {@link GameHooksRender#armorTexture}. */
    public static Object armorTexture(Object layer, Object item, boolean legs) throws Throwable {
        return GameHooksRender.armorTexture(layer, item, legs);
    }

    /** See {@link GameHooksRender#armorTextureOverlay}. */
    public static Object armorTextureOverlay(
            Object layer, Object item, boolean legs, Object overlay) throws Throwable {
        return GameHooksRender.armorTextureOverlay(layer, item, legs, overlay);
    }

    /** See {@link GameHooksRender#itemData}. */
    public static Object itemData(Object stack) {
        return GameHooksRender.itemData(stack);
    }

    /** See {@link GameHooksRender#setItemData}. */
    public static void setItemData(Object stack, Object value) {
        GameHooksRender.setItemData(stack, value);
    }

    /** See {@link GameHooksRender#resetCameraSmoothing}. */
    public static void resetCameraSmoothing() {
        GameHooksRender.resetCameraSmoothing();
    }

    /** See {@link GameHooksCamera#look}. */
    public static void look(Object player, float yaw, float pitch) {
        GameHooksCamera.look(player, yaw, pitch);
    }

    /** See {@link GameHooksCamera#firstPersonHand}. */
    public static void firstPersonHand(Object itemRenderer, float partialTicks) {
        GameHooksCamera.firstPersonHand(itemRenderer, partialTicks);
    }

    /** See {@link GameHooksCamera#eventWheel}. */
    public static int eventWheel() {
        return GameHooksCamera.eventWheel();
    }

    /**
     * Multiplies the mouse turn of every frame (1 = the player's sensitivity; a zoom of 4x turns
     * about a quarter). Only the view: it is what a lower sensitivity option would do.
     */
    public static void setLookScale(float scale) {
        GameHooksCamera.setLookScale(scale);
    }

    /** The held item and the arm in first person are not drawn (the overlays stay). */
    public static void setHandHidden(boolean hidden) {
        GameHooksCamera.setHandHidden(hidden);
    }

    /** See {@link GameHooksCamera#setSmoothCamera}. */
    public static void setSmoothCamera(boolean on) {
        GameHooksCamera.setSmoothCamera(on);
    }

    /** See {@link GameHooksHud#setInventoryEffectsHidden}. */
    public static void setInventoryEffectsHidden(boolean hide) {
        GameHooksHud.setInventoryEffectsHidden(hide);
    }

    /** See {@link GameHooksHud#crosshair}. */
    public static boolean crosshair(Object gui) throws Throwable {
        return GameHooksHud.crosshair(gui);
    }

    /** See {@link GameHooksHud#inventoryEffects}. */
    public static Object inventoryEffects(Object player) throws Throwable {
        return GameHooksHud.inventoryEffects(player);
    }

    /** See {@link GameHooksRender#partialTicks}. */
    public static float partialTicks() {
        return GameHooksRender.partialTicks();
    }

    /** See {@link GameHooksNet#missedClicks}. */
    public static int missedClicks() {
        return GameHooksNet.missedClicks();
    }

    /** See {@link GameHooksNet#armMissPenalty}. */
    public static boolean armMissPenalty(Object controller) throws Throwable {
        return GameHooksNet.armMissPenalty(controller);
    }

    /** See {@link GameHooksNet#attackEntity}. */
    public static void attackEntity(Object controller, Object player, Object target)
            throws Throwable {
        GameHooksNet.attackEntity(controller, player, target);
    }

    /** See {@link GameHooksNet#rightClickEntityAt}. */
    public static boolean rightClickEntityAt(
            Object controller, Object player, Object target, Object hit) throws Throwable {
        return GameHooksNet.rightClickEntityAt(controller, player, target, hit);
    }

    /** See {@link GameHooksNet#interactEntity}. */
    public static boolean interactEntity(Object controller, Object player, Object target)
            throws Throwable {
        return GameHooksNet.interactEntity(controller, player, target);
    }

    /** See {@link GameHooksNet#windowClick}. */
    public static Object windowClick(
            Object controller, int windowId, int slot, int button, int mode, Object player)
            throws Throwable {
        return GameHooksNet.windowClick(controller, windowId, slot, button, mode, player);
    }

    /**
     * See {@link GameHooksNet#setSession}. It never throws ReflectiveOperationException: the clause
     * stays only so callers written when the swap was reflective (the Loader's Accounts catches it)
     * keep compiling. A link failure surfaces as a LinkageError (BootstrapMethodError).
     */
    public static void setSession(Object session) throws ReflectiveOperationException {
        GameHooksNet.setSession(session);
    }

    /** See {@link GameHooksHud#hoveredSlot}. */
    public static int hoveredSlot(Object screen) {
        return GameHooksHud.hoveredSlot(screen);
    }

    /** See {@link GameHooksNet#setSlot}. */
    public static void setSlot(Object container, int slot, Object stack) throws Throwable {
        GameHooksNet.setSlot(container, slot, stack);
    }

    /** See {@link GameHooksNet#setCursor}. */
    public static void setCursor(Object inventory, Object stack) throws Throwable {
        GameHooksNet.setCursor(inventory, stack);
    }

    /** See {@link GameHooksEntity#entityStatus}. */
    public static void entityStatus(Object entity, byte status) throws Throwable {
        GameHooksEntity.entityStatus(entity, status);
    }

    /** See {@link GameHooksEntity#entityMetadata}. */
    public static void entityMetadata(Object watcher, Object list) throws Throwable {
        GameHooksEntity.entityMetadata(watcher, list);
    }

    /** See {@link GameHooksEntity#playerHealth}. */
    public static void playerHealth(Object player, float health) throws Throwable {
        GameHooksEntity.playerHealth(player, health);
    }

    /** See {@link GameHooksNet#setWindowItems}. */
    public static void setWindowItems(Object container, Object stacks) throws Throwable {
        GameHooksNet.setWindowItems(container, stacks);
    }

    /** See {@link GameHooksHud#playerList}. */
    public static void playerList(Object overlay, int width, Object scoreboard, Object objective)
            throws Throwable {
        GameHooksHud.playerList(overlay, width, scoreboard, objective);
    }

    /** See {@link GameHooksEntity#renderEntity}. */
    public static boolean renderEntity(Object manager, Object entity, float partialTicks)
            throws Throwable {
        return GameHooksEntity.renderEntity(manager, entity, partialTicks);
    }

    /** See {@link GameHooksEntity#gameHitbox}. */
    public static void gameHitbox(
            Object manager,
            Object entity,
            double x,
            double y,
            double z,
            float yaw,
            float partialTicks)
            throws Throwable {
        GameHooksEntity.gameHitbox(manager, entity, x, y, z, yaw, partialTicks);
    }

    /** See {@link GameHooksEntity#drawnCount}. */
    public static int drawnEntityCount() {
        return GameHooksEntity.drawnCount();
    }

    /**
     * Before RenderGlobal.renderEntities in each world pass: the list of drawn entities starts
     * anew, so a frame with two world passes does not list an entity twice.
     */
    public static void drawnEntitiesBegin() {
        GameHooksEntity.endDrawnEntities();
    }

    /** See {@link GameHooksEntity#drawnEntity}. */
    public static Object drawnEntity(int i) {
        return GameHooksEntity.drawnEntity(i);
    }

    /** See {@link GameHooksRender#worldFov}. */
    public static float worldFov() {
        return GameHooksRender.worldFov();
    }

    /** See {@link GameHooksEntity#renderMultipass}. */
    public static void renderMultipass(Object manager, Object entity, float partialTicks)
            throws Throwable {
        GameHooksEntity.renderMultipass(manager, entity, partialTicks);
    }

    /** See {@link GameHooksEntity#ghostInvisible}. */
    public static boolean ghostInvisible(Object entity) throws Throwable {
        return GameHooksEntity.ghostInvisible(entity);
    }

    /** See {@link GameHooksEntity#ghostColor}. */
    public static void ghostColor(float r, float g, float b, float a) throws Throwable {
        GameHooksEntity.ghostColor(r, g, b, a);
    }

    /** See {@link GameHooksEntity#ghostInvisibleToPlayer}. */
    public static boolean ghostInvisibleToPlayer(Object entity, Object player) throws Throwable {
        return GameHooksEntity.ghostInvisibleToPlayer(entity, player);
    }

    /** See {@link GameHooksEntity#ghostLayers}. */
    public static void ghostLayers(
            Object renderer,
            Object entity,
            float limbSwing,
            float limbSwingAmount,
            float partialTicks,
            float ageInTicks,
            float netHeadYaw,
            float headPitch,
            float scale)
            throws Throwable {
        GameHooksEntity.ghostLayers(
                renderer,
                entity,
                limbSwing,
                limbSwingAmount,
                partialTicks,
                ageInTicks,
                netHeadYaw,
                headPitch,
                scale);
    }

    /** See {@link GameHooksEntity#ghostFire}. */
    public static boolean ghostFire(Object entity) throws Throwable {
        return GameHooksEntity.ghostFire(entity);
    }

    /** See {@link GameHooksEntity#ghostPotionColor}. */
    public static int ghostPotionColor(Object watcher, int id) throws Throwable {
        return GameHooksEntity.ghostPotionColor(watcher, id);
    }

    /** See {@link GameHooksEntity#ghostHurt}. */
    public static boolean ghostHurt(Object renderer, Object entity, float partialTicks)
            throws Throwable {
        return GameHooksEntity.ghostHurt(renderer, entity, partialTicks);
    }

    /** See {@link GameHooksEntity#ghost}. */
    public static boolean ghost(Object entity) {
        return GameHooksEntity.ghost(entity);
    }

    /** See {@link GameHooksEntity#hidden}. */
    public static boolean hidden(Object entity) {
        return GameHooksEntity.hidden(entity);
    }

    /** See {@link GameHooksHud#playerListName}. */
    public static Object playerListName(Object overlay, Object info) throws Throwable {
        return GameHooksHud.playerListName(overlay, info);
    }

    /** See {@link GameHooksEntity#entityColor}. */
    public static int entityColor(
            Object renderer, Object entity, float brightness, float partialTicks) throws Throwable {
        return GameHooksEntity.entityColor(renderer, entity, brightness, partialTicks);
    }

    /** See {@link GameHooksEntity#tint}. */
    public static int entityTint(Object entity) {
        return GameHooksEntity.tint(entity);
    }

    /** See {@link GameHooksEntity#nametag}. */
    /** See {@link GameHooksEntity#nameShown}. */
    public static boolean nameShown(Object entity) {
        return GameHooksEntity.nameShown(entity);
    }

    public static Object nametag(Object entity) throws Throwable {
        return GameHooksEntity.nametag(entity);
    }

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

    /**
     * What a listener's {@link HookSink#blockModel} returns to leave the block out of the chunk
     * mesh: its model is not drawn at all.
     */
    public static final Object NO_BLOCK_MODEL = new Object();
}
