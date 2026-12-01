/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.bridge.hooks;

import java.util.List;

/**
 * Whoever receives the game's events.
 *
 * <p>Internal to SteinBridge: the Bridge only knows there may be listeners, registered through
 * ServiceLoader (META-INF/services/dev.xavier.stein.bridge.hooks.HookSink). There are two today —
 * the Bridge's own visual options ({@code dev.xavier.stein.bridge.lens.Lens}) and the Stein Loader,
 * which relays to the mods through its API ({@code dev.xavier.stein.loader.api}). Each hook has a
 * default (nothing, or the game's value): a listener only writes the ones it wants. With more than
 * one, {@link Sinks} delivers to all of them, in classpath order.
 *
 * <p>Game types arrive as Object (the game's class names are obfuscated). Everything runs on the
 * game thread.
 */
public interface HookSink {

    /** Before Minecraft.startGame: the game exists, nothing has been loaded. */
    default void beforeStartGame() {}

    /** After startGame: window, resources and options are ready. */
    default void afterStartGame() {}

    /** End of each client tick. */
    default void tickEnd() {}

    /**
     * After every frame (the end of Display.update, after the buffer swap), in menus and loading
     * screens too: the boundary a per-frame measurement needs.
     */
    default void frameEnd() {}

    /** After each keyboard event handled by the game. */
    default void keyInput() {}

    /** After each mouse event handled by the game. */
    default void mouseInput() {}

    /** After the HUD. */
    default void overlay(float partialTicks) {}

    /** Before the open screen draws itself. */
    default void beforeDrawScreen(Object screen, int mouseX, int mouseY, float partialTicks) {}

    /** After the open screen draws itself. */
    default void afterDrawScreen(Object screen, int mouseX, int mouseY, float partialTicks) {}

    /**
     * Mouse event on an open screen, before it.
     *
     * @return true so the screen does not receive the event
     */
    default boolean guiMouseInput(Object screen) {
        return false;
    }

    /**
     * Chat message from the server, before the chat.
     *
     * @return the message (the same or another), or null to discard it
     */
    default Object chat(Object message) {
        return message;
    }

    /**
     * Any message about to enter the chat (from the server, the game or a mod), after {@link
     * #chat}; id is the game's line id (0, or the one a message replaced in place carries).
     *
     * @return the message (the same or another IChatComponent), or null to keep it out
     */
    default Object chatLine(Object message, int id) {
        return message;
    }

    /**
     * A chat row was just drawn, in the chat's own coordinates (already moved and scaled): the
     * row's text starts at x, y; width is its dark box's width; alpha how visible it is (0 to 255).
     * Every row on screen, every frame: answer quickly, without allocating.
     *
     * @param message the message the row belongs to (IChatComponent)
     */
    default void chatRowDrawn(Object message, int x, int y, int width, int alpha) {}

    /**
     * A key typed on an open screen, before the screen gets it.
     *
     * @return true so the screen does not receive it
     */
    default boolean guiKey(Object screen, char c, int key) {
        return false;
    }

    /**
     * A click on a chat text (the part under the mouse, IChatComponent) in the chat screen, before
     * the game runs its click event.
     *
     * @return true so the game does not run it
     */
    default boolean chatClick(Object screen, Object component) {
        return false;
    }

    /** Joining a server or world completed. */
    default void joinGame() {}

    /** Right side of F3: lines to add after SteinBridge's. */
    default void debugInfoRight(List<String> lines) {}

    /** Bottom-left corner of the main menu: lines after "Minecraft 1.8.9" and SteinBridge's. */
    default void mainMenuBranding(List<String> lines) {}

    /** Screen built (after initGui): buttons and its button list, to add your own. */
    default void guiInit(Object screen, List<Object> buttons) {}

    /**
     * Button clicked on a screen, before its actionPerformed.
     *
     * @return true so the screen does not receive the click
     */
    default boolean guiAction(Object screen, Object button) {
        return false;
    }

    /**
     * Field of view of the frame, after the EntityRenderer.getFOVModifier computations.
     *
     * @return the field of view to use
     */
    default float fov(float fov, float partialTicks, boolean useFovSetting) {
        return fov;
    }

    /**
     * A mouse wheel turn in the game's input loop, before the game uses it for the hotbar slot or
     * the spectator's flying speed (the game does so with a screen open too; the screen gets the
     * wheel on its own path either way).
     *
     * @param wheel the event's wheel: positive up, negative down
     * @return true to take it: the game sees no wheel
     */
    default boolean mouseWheel(int wheel) {
        return false;
    }

    /**
     * The player's FOV factor (speed, sprint, bow), before EntityRenderer's smoothing.
     *
     * @return the factor to use
     */
    default float fovModifier(float modifier) {
        return modifier;
    }

    /** Before the block and item atlas (TextureMap) is built, on every resource reload. */
    default void textureStitch(Object textureMap) {}

    /** Models and atlas ready, on every resource reload. */
    default void modelsReloaded() {}

    /**
     * Model of a drawn item.
     *
     * @return the model to use (IBakedModel)
     */
    default Object itemModel(Object stack, Object model) {
        return model;
    }

    /**
     * Texture of a worn armor piece: layer 1 (2 for leggings), overlay null or the layer name
     * ("overlay").
     *
     * @return the ResourceLocation to use
     */
    default Object armorTexture(Object stack, int layer, String overlay, Object location) {
        return location;
    }

    /**
     * Model of a marked block (GameHooks.watchBlockModel) assembled in the chunk, on the assembly
     * threads — several at the same time.
     *
     * @return the model to use (IBakedModel)
     */
    default Object blockModel(Object world, Object state, Object pos, Object model) {
        return model;
    }

    /**
     * The player's hit on an entity by click, before the server.
     *
     * @return true to cancel
     */
    default boolean attackEntity(Object target) {
        return false;
    }

    /**
     * Right click on an entity (the two interactions of rightClickMouse), before the server.
     *
     * @return true to cancel
     */
    default boolean interactEntity(Object target) {
        return false;
    }

    /**
     * PlayerControllerMP.windowClick, before the server: any click on a slot.
     *
     * @return true to cancel
     */
    default boolean windowClick(int windowId, int slot, int button, int mode) {
        return false;
    }

    /**
     * A slot changed from the server (S2F), already applied; window -1 and slot -1 = the item on
     * the cursor.
     */
    default void slotChanged(int windowId, int slot, Object stack) {}

    /** The server sent all the items of a window (S30), already applied. */
    default void windowItems(int windowId) {}

    /**
     * An entity took damage (S19, status 2), before the effect on the client.
     *
     * @return true to cancel the effect
     */
    default boolean entityHurt(Object entity) {
        return false;
    }

    /** An entity died (S19, status 3), before the animation. */
    default void entityDeath(Object entity) {}

    /**
     * The health or absorption of a living entity changed (S1C for others, S06 for the player),
     * already applied.
     */
    default void healthChanged(
            Object entity,
            float oldHealth,
            float newHealth,
            float oldAbsorption,
            float newAbsorption) {}

    /**
     * Name of a player in the Tab list (NetworkPlayerInfo).
     *
     * @return the name to show
     */
    default String playerListName(Object playerInfo, String name) {
        return name;
    }

    /**
     * Should this entity not be drawn? Called in place of RenderGlobal.renderEntities'
     * renderEntityStatic (and in our own passes, such as the entity shadow): true means the whole
     * draw does not happen — body, armor, name and shadow. It is what a mod uses to hide players
     * (its own clan, for example).
     */
    default boolean hideEntity(Object entity) {
        return false;
    }

    /**
     * How the entity looks in this frame: asked once per entity per frame, only while {@link
     * EntityLooks#active} (the listener turns that on), and kept for every renderer path of the
     * frame. {@code out} starts at the game's look; the listener changes what it wants.
     *
     * <p>The default answers with the older per-entity questions ({@link #hideEntity}, {@link
     * #ghostEntity}, {@link #entityColor}), for a listener that only implements those.
     */
    default void entityLook(Object entity, EntityLook out) {
        if (hideEntity(entity)) {
            out.visibility = EntityLook.HIDDEN;
            return;
        }
        if (ghostEntity(entity)) {
            out.visibility = EntityLook.GHOST;
        }
        int tint = entityColor(entity, 0);
        if (tint >>> 24 != 0) {
            out.tint = tint;
        }
    }

    /**
     * How an item stack looks in this frame and context ({@link ItemLook}): asked once per stack,
     * context and frame, only while {@link ItemLooks#active}. {@code out} starts at the game's
     * look, with the model the game (and {@link #itemModel}) chose.
     */
    default void itemLook(Object stack, ItemLook out) {}

    /**
     * The values read once per frame ({@link FrameLook}: fog, sky color, block highlight), only
     * while {@link FrameLook#active}. {@code out} starts at the game's values.
     */
    default void frameLook(FrameLook out) {}

    /**
     * Drawing at one of the world's layers ({@link WorldLayers}), with the camera matrix. Called
     * only for the layers the listener asked for ({@link WorldLayers#setWanted}).
     */
    default void worldLayer(int layer, float partialTicks) {}

    /**
     * Should the game's own F3+B box of this entity be left out? Asked for every entity drawn while
     * F3+B is on: true when the listener draws hit boxes of its own.
     */
    default boolean hideGameHitbox(Object entity) {
        return false;
    }

    /**
     * Should this entity be drawn as a <b>ghost</b>? It is the same drawing the game already does
     * for the invisible and for your team (15% opacity, without writing depth), except that armor
     * and the held item are also left out — in the game they stay solid, and that is why an
     * invisible player in armor becomes "walking armor".
     *
     * <p>Whoever is hidden ({@link #hideEntity}) does not get here: vanishing beats becoming a
     * ghost.
     */
    default boolean ghostEntity(Object entity) {
        return false;
    }

    /**
     * The Tab list, in place of the game's (GuiIngame.renderGameOverlay).
     *
     * @return true so the game does not draw its own
     */
    default boolean playerList(Object overlay, int width, Object scoreboard, Object objective) {
        return false;
    }

    /**
     * The color a living entity is tinted with this frame (ARGB; the alpha is how strong), the one
     * the game uses for the damage red and the creeper's flash. Asked for every living entity every
     * frame: answer quickly, without allocating.
     *
     * @param color the game's own (0: none)
     * @return the color to use (0: none)
     */
    default int entityColor(Object entity, int color) {
        return color;
    }

    /**
     * Name above the head of a living entity (IChatComponent).
     *
     * @return the name to show
     */
    default Object nametag(Object entity, Object name) {
        return name;
    }

    /**
     * End of the drawn world, before the upper clouds and the hand, with the camera matrix
     * (RenderWorldLastEvent).
     */
    default void renderWorld(float partialTicks) {}

    /**
     * Server plugin packet (S3FPacketCustomPayload), on the game thread: the channel is a copy of
     * the bytes.
     */
    default void customPayload(String channel, byte[] data) {}

    /**
     * What the player sends (chat or command), before it goes out.
     *
     * @return the message (the same or another), or null to not send it
     */
    default String sendChat(String message) {
        return message;
    }

    /**
     * A sound about to play (ISound).
     *
     * @return the sound (the same or another), or null to not play it
     */
    default Object playSound(Object sound) {
        return sound;
    }

    // ---- the points added for the Loader's typed events (D18) ----
    // Each one is asked only while HookWanted says someone listens (the Loader turns the flags on
    // and off with its listeners): with nobody listening the game pays one static field read.

    /** Start of each client tick (before Minecraft.runTick). {@link HookWanted#tickStart}. */
    default void tickStart() {}

    /** Start of each frame (before EntityRenderer.updateCameraAndRender). */
    default void frameStart() {}

    /**
     * The client world changed (Minecraft.loadWorld: joining, a dimension change, leaving), with
     * the world already set and before the player spawns in it. Either may be null.
     */
    default void worldChanged(Object previous, Object world) {}

    /** A chunk's data arrived from the server and was filled in (Chunk). */
    default void chunkLoaded(Object chunk) {}

    /** A chunk is about to be unloaded (Chunk). */
    default void chunkUnloaded(Object chunk) {}

    /** An entity joined the client world (Entity). */
    default void entityAdded(Object entity) {}

    /** An entity left the client world (Entity). */
    default void entityRemoved(Object entity) {}

    /**
     * A keyboard event of the game's input loop, before the game sees it; its data is in
     * org.lwjgl.input.Keyboard's current event.
     *
     * @return true so the game never sees the event (nor {@link #keyInput} for it)
     */
    default boolean keyInputPre() {
        return false;
    }

    /** Likewise for a mouse event (org.lwjgl.input.Mouse's current event). */
    default boolean mouseInputPre() {
        return false;
    }

    /** The frame's mouse turn, which the listener may change ({@link LookTurn}). */
    default void mouseLook(LookTurn turn) {}

    /** The player's movement input was just read from the keys (MovementInput). */
    default void movementInput(Object input) {}

    /**
     * The selected hotbar slot changed (keys, wheel, a mod), right before the game tells the
     * server.
     *
     * @return the slot to keep (previous: the change is undone)
     */
    default int hotbarSelect(int previous, int slot) {
        return slot;
    }

    /**
     * A screen is about to open (Minecraft.displayGuiScreen; null closes the current one).
     *
     * @return the screen to open (the same, another or null), or {@link #KEEP_SCREEN} to keep the
     *     current one
     */
    default Object screenOpen(Object current, Object screen) {
        return screen;
    }

    /** What {@link #screenOpen} returns to cancel the opening. */
    Object KEEP_SCREEN = new Object();

    /** Before a screen's initGui (the buttons are cleared and rebuilt by it). */
    default void screenInitPre(Object screen) {}

    /**
     * Before the open screen draws itself.
     *
     * @return true so the screen is not drawn this frame
     */
    default boolean screenDrawPre(Object screen, int mouseX, int mouseY, float partialTicks) {
        beforeDrawScreen(screen, mouseX, mouseY, partialTicks);
        return false;
    }

    /** After a screen handled a typed key ({@link #guiKey} did not keep it). */
    default void guiKeyPost(Object screen, char c, int key) {}

    /** After a screen handled a mouse event. */
    default void guiMouseInputPost(Object screen) {}

    /** After a screen's actionPerformed. */
    default void guiActionPost(Object screen, Object button) {}

    /**
     * A screen's background (the dark gradient in a world, the dirt outside): before (true skips
     * it) and after.
     */
    default boolean screenBackground(Object screen, boolean post) {
        return false;
    }

    /** An item's tooltip lines (ItemStack.getTooltip), which the listener may change. */
    default void tooltip(Object stack, List<String> lines, boolean advanced) {}

    /**
     * A tooltip about to be drawn on a screen (stack null for a text tooltip): before (true skips
     * it) and after.
     */
    default boolean tooltipDraw(Object stack, List<String> lines, int x, int y, boolean post) {
        return false;
    }

    /** Left side of F3: lines the listener may change. */
    default void debugInfoLeft(List<String> lines) {}

    /**
     * One of the game's HUD parts ({@link HudParts}) drawn by the game in its own place: before
     * (true skips it) and after, with the part's box in GUI pixels.
     */
    default boolean hudElement(
            int part, boolean post, int x, int y, int width, int height, float partialTicks) {
        return false;
    }

    /**
     * A chat packet's message before it reaches the chat (type 0 or 1) or the action bar (type 2).
     * The default asks {@link #chat} for types 0 and 1.
     *
     * @return the message, or null to drop it
     */
    default Object chatReceived(Object message, int type) {
        return type == 2 ? message : chat(message);
    }

    /**
     * A title packet (S45) about to reach the screen ({@link TitleText}).
     *
     * @return true to drop it
     */
    default boolean titleReceived(TitleText title) {
        return false;
    }

    /** The camera's angles for this frame, which the listener may change ({@link CameraAngles}). */
    default void cameraSetup(CameraAngles angles) {}

    /**
     * The roll of the hurt camera shake this frame.
     *
     * @return the angle to use (0: none)
     */
    default float hurtCamera(float angle) {
        return angle;
    }

    /**
     * @return true so the view does not bob this frame
     */
    default boolean viewBobbing() {
        return false;
    }

    /**
     * @return true so the first-person hand and held item are not drawn this frame
     */
    default boolean handDraw(float partialTicks) {
        return false;
    }

    /**
     * A particle about to be added (EffectRenderer.addEffect, EntityFX).
     *
     * @return true so it is never added
     */
    default boolean particleSpawn(Object particle) {
        return false;
    }

    /**
     * A play packet from the server, on the network thread, before it is handled.
     *
     * @return true to drop it
     */
    default boolean packetIn(Object packet) {
        return false;
    }

    /**
     * A play packet the client is about to send (NetHandlerPlayClient.addToSendQueue).
     *
     * @return the packet to send, or null to send nothing
     */
    default Object packetOut(Object packet) {
        return packet;
    }

    /**
     * A click on a block: left (start breaking) or right (use), before the server.
     *
     * @return true to cancel it
     */
    default boolean interactBlock(boolean right, Object pos, Object face) {
        return false;
    }

    /**
     * Using the held item (right click in the air or after a block did not take the click).
     *
     * @return true to cancel it
     */
    default boolean useItem(Object stack) {
        return false;
    }

    /** Before (post false) and after the local player's living update, every tick. */
    default void livingUpdate(Object player, boolean post) {}

    /**
     * The local player's input, sprint and flight for this tick are decided, and the game is about
     * to move the player (before super.onLivingUpdate in EntityPlayerSP.onLivingUpdate).
     */
    default void playerMove(Object player) {}

    /**
     * A missed swing is about to arm the game's click penalty.
     *
     * @return true to skip the penalty
     */
    default boolean missPenalty() {
        return false;
    }

    /**
     * The player's hit is about to stop sprinting and slow down.
     *
     * @return bits: 1 keeps the sprint, 2 also keeps the speed
     */
    default int hitSlowdown() {
        return 0;
    }
}
