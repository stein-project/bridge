/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.bridge.hooks;

import dev.xavier.stein.bridge.engine.LowDetail;
import dev.xavier.stein.gfx.SteinGameState;

import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.client.renderer.entity.RendererLivingEntity;
import net.minecraft.entity.DataWatcher;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.IChatComponent;

import java.util.Arrays;
import java.util.List;

/**
 * The entity side of {@link GameHooks}: hiding and ghosting entities, the status, metadata and
 * health packets, and the name above the head. The bodies of the {@code GameHooks} entry points
 * live here.
 *
 * <p>{@code GameHooks} forces this class to initialise from its own static initializer.
 */
final class GameHooksEntity {

    /**
     * The alpha of the mod's ghost renderModel is drawing, or -1 when it is not a ghost: written by
     * {@link #ghostInvisible}, which the game asks first, and read by {@link #ghostColor} a few
     * calls later in the same method. Entities are drawn on one thread, one at a time. The default
     * ghost ({@link EntityLook#GHOST_ALPHA}) is fainter than the 15% the game uses for an invisible
     * teammate: a ghost exists to let whoever is fighting behind be seen.
     */
    private static float drawingGhost = -1.0F;

    private GameHooksEntity() {}

    /** Forces this class to initialise: {@code GameHooks} calls it from its static initializer. */
    static void init() {}

    /**
     * In place of Entity.handleStatusUpdate in handleEntityStatus (S19). Status 2 is damage (red
     * animation, sway, sound): the listener can cancel the effect — client side only, the damage
     * belongs to the server. Status 3 is death: the listener is informed before the animation. The
     * other statuses go straight through.
     */
    static void entityStatus(Object entity, byte status) {
        if (GameHooks.SINK != null && entity != null) {
            if (status == 2) {
                try {
                    if (GameHooks.SINK.entityHurt(entity)) {
                        return;
                    }
                } catch (Throwable e) {
                    GameHooks.fail("entityHurt", e);
                }
            } else if (status == 3) {
                try {
                    GameHooks.SINK.entityDeath(entity);
                } catch (Throwable e) {
                    GameHooks.fail("entityDeath", e);
                }
            }
        }
        ((Entity) entity).handleStatusUpdate(status);
    }

    /**
     * In place of DataWatcher.updateWatchedObjectsFromList in handleEntityMetadata (S1C): applies,
     * and if the health or absorption of a living entity changed, the listener is informed — this
     * is how other players' health arrives.
     */
    @SuppressWarnings("unchecked")
    static void entityMetadata(Object watcher, Object list) {
        DataWatcher dataWatcher = (DataWatcher) watcher;
        Entity owner = GameHooks.SINK == null ? null : dataWatcher.owner;
        if (!(owner instanceof EntityLivingBase living)) {
            dataWatcher.updateWatchedObjectsFromList((List) list);
            return;
        }
        float h0 = living.getHealth();
        float a0 = living.getAbsorptionAmount();
        dataWatcher.updateWatchedObjectsFromList((List) list);
        healthAfter(living, h0, a0);
    }

    /**
     * In place of EntityPlayerSP.setPlayerSPHealth in handleUpdateHealth (S06): the player's own
     * health.
     */
    static void playerHealth(Object player, float health) {
        EntityPlayerSP self = (EntityPlayerSP) player;
        if (GameHooks.SINK == null) {
            self.setPlayerSPHealth(health);
            return;
        }
        float h0 = self.getHealth();
        float a0 = self.getAbsorptionAmount();
        self.setPlayerSPHealth(health);
        healthAfter(self, h0, a0);
    }

    private static void healthAfter(EntityLivingBase entity, float h0, float a0) {
        float h1 = entity.getHealth();
        float a1 = entity.getAbsorptionAmount();
        if (h1 != h0 || a1 != a0) {
            try {
                GameHooks.SINK.healthChanged(entity, h0, h1, a0, a1);
            } catch (Throwable e) {
                GameHooks.fail("healthChanged", e);
            }
        }
    }

    /**
     * In place of renderEntitySimple(entity, partialTicks) in RenderGlobal.renderEntities: whoever
     * listens can make the entity vanish.
     *
     * <p>It is the whole draw that does not happen — body, armor, name and shadow —, and not a game
     * invisibility (which still shows what the person wears). To whoever is looking, there is
     * nobody there.
     */
    static boolean renderEntity(Object manager, Object entity, float partialTicks) {
        if (hidden(entity)) {
            return false;
        }
        boolean drawn = ((RenderManager) manager).renderEntitySimple((Entity) entity, partialTicks);
        if (drawn && drawnCount < MAX_DRAWN) {
            if (drawnCount == drawnEntities.length) {
                drawnEntities = Arrays.copyOf(drawnEntities, drawnCount * 2);
            }
            drawnEntities[drawnCount++] = entity;
        }
        return drawn;
    }

    /**
     * More than any world has on screen: if a frame never reaches its end (GameHooks.frameEnd,
     * which empties the list), the list stops growing here.
     */
    private static final int MAX_DRAWN = 16384;

    /**
     * The entities RenderGlobal.renderEntities drew in this frame, in its order: the ones the game
     * itself chose to show (in the frustum, within the entity distance, not hidden by a mod). The
     * array is reused from frame to frame and only grows.
     */
    private static Object[] drawnEntities = new Object[256];

    private static int drawnCount;

    /** How many entities the game drew in this frame so far. */
    static int drawnCount() {
        return drawnCount;
    }

    /** The i-th of them, or null past the end. */
    static Object drawnEntity(int i) {
        return i >= 0 && i < drawnCount ? drawnEntities[i] : null;
    }

    /**
     * The frame is over (end of Display.update): the next one starts a new list. The old references
     * are cleared so a removed entity is not kept alive by it.
     */
    static void endDrawnEntities() {
        Arrays.fill(drawnEntities, 0, drawnCount, null);
        drawnCount = 0;
    }

    /**
     * In place of renderDebugBoundingBox inside RenderManager.doRenderEntity (the F3+B box, asked
     * only while it is on): a mod that draws hit boxes of its own can leave the game's out.
     */
    static void gameHitbox(
            Object manager,
            Object entity,
            double x,
            double y,
            double z,
            float yaw,
            float partialTicks) {
        if (GameHooks.SINK != null) {
            if (EntityLooks.of(entity).hides(EntityLook.PART_GAME_HITBOX)) {
                return;
            }
            try {
                if (GameHooks.SINK.hideGameHitbox(entity)) {
                    return;
                }
            } catch (Throwable e) {
                GameHooks.fail("hideGameHitbox", e);
            }
        }
        ((RenderManager) manager)
                .renderDebugBoundingBox((Entity) entity, x, y, z, yaw, partialTicks);
    }

    /** The same in the second pass (renderMultipass), for the entities drawn in two. */
    static void renderMultipass(Object manager, Object entity, float partialTicks) {
        if (hidden(entity)) {
            return;
        }
        // renderMultipass: the MCP table (stable_22) names this method renderWitherSkull.
        ((RenderManager) manager).renderWitherSkull((Entity) entity, partialTicks);
    }

    /**
     * In place of {@code isInvisible()} inside RendererLivingEntity.renderModel: a mod's ghost
     * comes in through the same door as the game's invisibility.
     *
     * <p>The game decides there between three paths — draw normally, do not draw, or draw at 15%
     * without writing depth (the ghost it already makes of someone invisible who is on your team).
     * Saying "invisible" here and "but not to you" just below, it is the game itself that draws the
     * ghost, with its own code.
     */
    static boolean ghostInvisible(Object entity) {
        boolean g = ghost(entity);
        drawingGhost = g ? EntityLooks.of(entity).ghostAlpha : -1.0F;
        return g || ((Entity) entity).isInvisible();
    }

    /**
     * In place of {@code GlStateManager.color(1, 1, 1, 0.15F)} in the same method, the only color
     * it sets (on the translucent path): a mod's ghost comes out fainter ({@link #GHOST_ALPHA});
     * the game's invisible teammate keeps its 15%.
     */
    static void ghostColor(float r, float g, float b, float a) {
        GlStateManager.color(r, g, b, drawingGhost >= 0.0F ? drawingGhost : a);
    }

    /**
     * In place of {@code isInvisibleToPlayer(player)} in the same method: a mod's ghost is visible
     * to me.
     */
    static boolean ghostInvisibleToPlayer(Object entity, Object player) {
        return !ghost(entity) && ((Entity) entity).isInvisibleToPlayer((EntityPlayer) player);
    }

    /**
     * In place of renderLayers(...) in RendererLivingEntity.doRender: the ghost comes out without
     * armor, without a held item and without a cape.
     *
     * <p>Without this it would be the game's, which draws the layers outside the invisibility — and
     * a 15% silhouette with solid armor on top shows nothing of what is behind it.
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    static void ghostLayers(
            Object renderer,
            Object entity,
            float limbSwing,
            float limbSwingAmount,
            float partialTicks,
            float ageInTicks,
            float netHeadYaw,
            float headPitch,
            float scale) {
        if (ghost(entity)) {
            return;
        }
        int hidden = EntityLooks.of(entity).hiddenParts | LowDetail.hiddenParts();
        if ((hidden & EntityLayers.LAYER_PARTS) != 0) {
            EntityLayers.render(
                    renderer,
                    entity,
                    hidden,
                    limbSwing,
                    limbSwingAmount,
                    partialTicks,
                    ageInTicks,
                    netHeadYaw,
                    headPitch,
                    scale);
            return;
        }
        ((RendererLivingEntity) renderer)
                .renderLayers(
                        (EntityLivingBase) entity,
                        limbSwing,
                        limbSwingAmount,
                        partialTicks,
                        ageInTicks,
                        netHeadYaw,
                        headPitch,
                        scale);
    }

    /**
     * In place of {@code canRenderOnFire()} inside Render.doRenderShadowAndFire: the ghost does not
     * catch fire on screen.
     *
     * <p>The flames are drawn outside the model, like the armor — without this, a 15% silhouette
     * would appear inside a solid fire, which is the opposite of what the ghost exists to do. It
     * keeps burning for the server and for everything else; it is only the screen.
     */
    static boolean ghostFire(Object entity) {
        return !ghost(entity) && ((Entity) entity).canRenderOnFire();
    }

    /**
     * In place of {@code getWatchableObjectInt(id)} inside EntityLivingBase.updatePotionEffects: a
     * ghost's potion color becomes zero, and without a color the game emits no particles at all.
     *
     * <p>The game already emits fewer particles for someone invisible (one in fifteen, instead of
     * one in two), but "fewer" still marks where the person is. Here it is none. Only in that
     * method: the color still counts for everything else.
     */
    static int ghostPotionColor(Object watcher, int id) {
        DataWatcher dataWatcher = (DataWatcher) watcher;
        Object owner = dataWatcher.owner;
        if (owner != null && ghost(owner)) {
            return 0;
        }
        return dataWatcher.getWatchableObjectInt(id);
    }

    /**
     * In place of {@code setDoRenderBrightness(...)} inside RendererLivingEntity.doRender: the
     * ghost does not flash red when taking damage.
     *
     * <p>It is what tints the whole model before the draw (the hit's red, the creeper's white, the
     * darkening on death) and tells the game to untint afterwards. Answering that it did not tint,
     * there is nothing to untint, and the silhouette comes out in its own color. Taking damage
     * stays the same for everything else.
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    static boolean ghostHurt(Object renderer, Object entity, float partialTicks) {
        if (ghost(entity)) {
            SteinGameState.brightnessSet(renderer, entity, false);
            return false;
        }
        boolean on =
                ((RendererLivingEntity) renderer)
                        .setDoRenderBrightness((EntityLivingBase) entity, partialTicks);
        // The damage color, for the new renderer.
        SteinGameState.brightnessSet(renderer, entity, on);
        return on;
    }

    /**
     * Does any mod want this entity as a ghost? Hidden wins: whoever vanished does not become a
     * ghost.
     */
    static boolean ghost(Object entity) {
        if (SKIP_GHOST_QUERY) {
            return false;
        }
        // The frame's look, asked of the listeners once per entity per frame (EntityLooks): the
        // game's five call sites, the player pose and the potion particles all read the same one.
        return EntityLooks.of(entity).visibility == EntityLook.GHOST;
    }

    /**
     * {@code -Dsteinbridge.diag.noGhost=true}: does not ask the mods whether the entity is a ghost.
     * Only for measuring — it is what isolates, in an A/B comparison, the cost of the ghost (since
     * EntityLooks, the question itself is asked once per entity per frame).
     */
    private static final boolean SKIP_GHOST_QUERY = HookOptions.SKIP_GHOST_QUERY;

    /** Is the entity hidden by any mod? Also serves our own passes (entity shadow). */
    static boolean hidden(Object entity) {
        return EntityLooks.of(entity).visibility == EntityLook.HIDDEN;
    }

    /** The entity {@link #nameShown} last asked about, and the name the listeners gave it. */
    private static Object lastEntity;

    private static Object lastName;

    /**
     * Whether the name above the head is drawn at all: not when the listeners left it empty (a mod
     * hiding it). Asked by canRenderName just before getDisplayName for the same entity: the name
     * found here is the one {@link #nametag} hands out next, so the listeners run once.
     */
    static boolean nameShown(Object entity) {
        if (EntityLooks.of(entity).hides(EntityLook.PART_NAME_LABEL)) {
            lastEntity = null;
            return false;
        }
        Object name = askName(entity);
        lastEntity = entity;
        lastName = name;
        return !(name instanceof IChatComponent c) || hasText(c);
    }

    /**
     * {@code !c.getUnformattedText().isEmpty()} without building the text: a plain text component
     * with no siblings (the names of players and mobs) answers by its own text.
     */
    private static boolean hasText(IChatComponent c) {
        if (c instanceof ChatComponentText t && t.getSiblings().isEmpty()) {
            return !t.getChatComponentText_TextValue().isEmpty();
        }
        return !c.getUnformattedText().isEmpty();
    }

    /**
     * In place of getColorMultiplier in RendererLivingEntity.setBrightness: the tint the entity is
     * drawn with (the creeper's flash; the damage red comes after it, in the game's code). Where
     * the game has none, the listener may give one; the game's own always wins.
     *
     * <p>The listener's alpha is how strong the tint is; the game's is the opposite (setBrightness
     * blends {@code 1 - alpha} of the color), so it is turned around here.
     */
    @SuppressWarnings("unchecked")
    static int entityColor(Object renderer, Object entity, float brightness, float partialTicks) {
        int color =
                ((RendererLivingEntity<EntityLivingBase>) renderer)
                        .getColorMultiplier((EntityLivingBase) entity, brightness, partialTicks);
        if (color >>> 24 != 0) {
            return color;
        }
        return toGame(EntityLooks.of(entity).tint);
    }

    /** A listener's color (alpha = strength) as getColorMultiplier's (alpha = 1 - strength). */
    private static int toGame(int color) {
        int strength = Math.min(254, color >>> 24);
        return strength == 0 ? 0 : (255 - strength) << 24 | color & 0xFFFFFF;
    }

    /**
     * The listener's tint for an entity the game itself would not tint (a player: their renderer
     * has no color of its own), for the new renderer's player path, which draws without the game's
     * setBrightness. The alpha is the strength.
     */
    static int tint(Object entity) {
        return EntityLooks.of(entity).tint;
    }

    /**
     * In place of getDisplayName() in RendererLivingEntity.renderName: the name above the head,
     * which the listener can change.
     */
    static Object nametag(Object entity) {
        if (entity == lastEntity) {
            lastEntity = null; // asked a moment ago by canRenderName
            return lastName;
        }
        return askName(entity);
    }

    private static Object askName(Object entity) {
        Object name = ((EntityLivingBase) entity).getDisplayName();
        if (GameHooks.SINK != null && name != null) {
            try {
                Object n = GameHooks.SINK.nametag(entity, name);
                if (n != null) {
                    return n;
                }
            } catch (Throwable e) {
                GameHooks.fail("nametag", e);
            }
        }
        return name;
    }
}
