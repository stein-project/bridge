/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.bridge.engine;

import dev.xavier.stein.bridge.core.Log;
import dev.xavier.stein.bridge.hooks.EntityLook;
import dev.xavier.stein.bridge.hooks.EntityLooks;
import dev.xavier.stein.bridge.hooks.GameHooks;
import dev.xavier.stein.gfx.SteinEntityDeferred;

import net.minecraft.block.Block;
import net.minecraft.block.BlockLeavesBase;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockModelShapes;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.client.resources.model.IBakedModel;
import net.minecraft.client.resources.model.WeightedBakedModel;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLiving;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.boss.IBossDisplayData;
import net.minecraft.entity.item.EntityArmorStand;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.item.EntityXPOrb;
import net.minecraft.entity.monster.EntityGhast;
import net.minecraft.entity.monster.EntityGiantZombie;
import net.minecraft.entity.monster.EntityGuardian;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.EnumFacing;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.storage.ExtendedBlockStorage;

import java.util.Arrays;

/**
 * Leaves out the body of an entity that is wholly behind a wall.
 *
 * <p>The game draws every entity inside the view frustum whose chunk section can be seen, and a
 * closed room in the open does not hide the sections around it: with 400 players outside, a frame
 * from inside the room costs the same as one with all of them in sight, though the depth test then
 * throws every pixel away. Here an entity is skipped only when a layer of solid cubes covers all of
 * it ({@link WallCover}), so the picture is the same.
 *
 * <p>Skipped is only Render.doRender's body: the name above the head, which the game shows through
 * walls, is still stored, and the ground shadow and the mods' list of drawn entities do not change.
 * The camera is the real one (read back from the view matrix: bobbing, damage tilt and third person
 * included). The covering layer found is kept and checked again on every frame against the blocks
 * of that moment, so a broken wall shows who is behind it on the same frame; an entity starts to be
 * skipped only after {@link #SETTLE} ticks behind a wall, the time a placed block takes to appear
 * in the chunk's drawing.
 *
 * <p>Never skipped: the camera's own entity, whoever a mod draws in another way (ghost, outline,
 * scale), bosses, guardians and other shapes that reach far outside their box, a leashed animal
 * (the rope), sleeping or dying players, and everything while the F3+B boxes or the spectator
 * outlines are on.
 *
 * <p>{@code -Dsteinbridge.opt.vanillaEntityOcclusion=true}: draws everybody, as the game does.
 */
public final class EntityOcclusion {

    private static final boolean VANILLA = EngineOptions.VANILLA_ENTITY_OCCLUSION;
    private static final boolean STATS = EngineOptions.ENTITY_OCCLUSION_STATS;

    /** Ticks an entity stays behind a wall before it is skipped. */
    private static final int SETTLE = 10;

    /** Ticks between two searches for a wall in front of an entity in sight. */
    private static final int SEARCH_EVERY = 8;

    /** Room around the box: arms, armor and cape; with something in the hand; an item's bobbing. */
    private static final double REACH = 1.1;

    private static final double REACH_HELD = 1.7;
    private static final double REACH_ITEM = 0.6;

    // What is known of each entity, by its id (a clash only costs a new search).
    private static final int SLOTS = 4096;
    private static final int[] slotId = new int[SLOTS];
    private static final int[] slotAxis = new int[SLOTS];
    private static final int[] slotLayer = new int[SLOTS];

    /** Tick of the last search (in sight), or since when it is behind a wall. */
    private static final int[] slotTick = new int[SLOTS];

    private static final boolean[] slotCovered = new boolean[SLOTS];

    /** Per block state id: 0 not asked yet, 1 solid cube, 2 anything else. */
    private static final byte[] solidState = new byte[1 << 16];

    /** The missing model of the resources the answers above came from: a new one at each reload. */
    private static Object modelsOf;

    private static World world;
    private static final WallCover COVER = new WallCover(EntityOcclusion::solid);

    private static int asked;
    private static int skipped;
    private static int searches;
    private static long statsAt;

    static {
        Arrays.fill(slotId, Integer.MIN_VALUE);
        if (VANILLA) {
            Log.info("entities", "entities behind walls drawn (vanilla)");
        }
    }

    private EntityOcclusion() {}

    /**
     * Whether the entity about to be drawn at {@code x, y, z} (relative to the camera's entity) is
     * behind a wall. When it is, its name was already stored and the draw must not happen.
     */
    static boolean skip(Object render, Object entity, double x, double y, double z) {
        if (VANILLA || !SteinEntityDeferred.capturing()) {
            return false;
        }
        Entity e = (Entity) entity;
        double reach = reach(e);
        if (reach < 0.0 || !hidden(e, x, y, z, reach)) {
            return false;
        }
        SteinEntityDeferred.renderName(render, entity, x, y, z);
        return true;
    }

    /** How far the drawing may go beyond the entity's box, or -1 for one that is always drawn. */
    private static double reach(Entity e) {
        if (e instanceof EntityItem || e instanceof EntityXPOrb) {
            return look(e) ? REACH_ITEM : -1.0;
        }
        if (!(e instanceof EntityLivingBase living)
                || living.deathTime > 0
                || e instanceof IBossDisplayData
                || e instanceof EntityGhast
                || e instanceof EntityGiantZombie
                || e instanceof EntityGuardian
                || (e instanceof EntityLiving mob && mob.getLeashed())
                || (e instanceof EntityPlayer p && p.isPlayerSleeping())
                || !look(e)) {
            return -1.0;
        }
        return e instanceof EntityArmorStand || living.getHeldItem() != null ? REACH_HELD : REACH;
    }

    /** Drawn as the game draws it: no mod's ghost, outline or scale. */
    private static boolean look(Entity e) {
        if (GameHooks.ghost(e)) {
            return false;
        }
        if (!EntityLooks.active()) {
            return true;
        }
        EntityLook l = EntityLooks.of(e);
        return l.visibility == EntityLook.VISIBLE && l.outline == 0 && l.scale == 1.0F;
    }

    private static boolean hidden(Entity e, double x, double y, double z, double reach) {
        Minecraft mc = Minecraft.getMinecraft();
        RenderManager manager = mc.getRenderManager();
        if (e == mc.getRenderViewEntity()
                || e == mc.thePlayer
                || manager.isDebugBoundingBox()
                || mc.renderGlobal.isRenderEntityOutlines()
                || !camera(manager)) {
            return false;
        }
        world = e.worldObj;
        BlockModelShapes shapes = mc.getBlockRendererDispatcher().getBlockModelShapes();
        Object models = shapes.getModelManager().getMissingModel();
        if (models != modelsOf) {
            modelsOf = models;
            Arrays.fill(solidState, (byte) 0);
        }
        AxisAlignedBB b = e.getEntityBoundingBox();
        // the box where it is drawn: the entity's place is interpolated between two ticks
        double dx = manager.renderPosX + x - e.posX;
        double dy = manager.renderPosY + y - e.posY;
        double dz = manager.renderPosZ + z - e.posZ;
        COVER.box(
                b.minX + dx - reach,
                b.minY + dy - 0.5,
                b.minZ + dz - reach,
                b.maxX + dx + reach,
                b.maxY + dy + reach,
                b.maxZ + dz + reach);
        int id = e.getEntityId();
        int s = id & SLOTS - 1;
        int tick = mc.ingameGUI.getUpdateCounter();
        if (slotId[s] != id) {
            slotId[s] = id;
            slotCovered[s] = false;
            slotTick[s] = tick - (id & SEARCH_EVERY - 1);
        }
        boolean covered = slotCovered[s];
        if (covered) {
            covered = COVER.covers(slotAxis[s], slotLayer[s]) || search(s);
            if (!covered) {
                slotTick[s] = tick;
            }
        } else if (tick - slotTick[s] >= SEARCH_EVERY || tick < slotTick[s]) {
            slotTick[s] = tick;
            covered = search(s);
        }
        slotCovered[s] = covered;
        boolean skip = covered && tick - slotTick[s] >= SETTLE;
        if (STATS) {
            stats(skip);
        }
        return skip;
    }

    private static boolean search(int s) {
        searches++;
        for (int axis = 0; axis < 3; axis++) {
            int layer = COVER.find(axis);
            if (layer != WallCover.NONE) {
                slotAxis[s] = axis;
                slotLayer[s] = layer;
                return true;
            }
        }
        return false;
    }

    /**
     * The eye in the world: the point the view matrix takes to the origin. false for a matrix that
     * cannot be undone.
     */
    private static boolean camera(RenderManager manager) {
        float[] m = GLMatrix.current();
        double a = m[0], b = m[4], c = m[8];
        double d = m[1], e = m[5], f = m[9];
        double g = m[2], h = m[6], i = m[10];
        double det = a * (e * i - f * h) - b * (d * i - f * g) + c * (d * h - e * g);
        if (!(Math.abs(det) > 1.0e-6)) {
            return false;
        }
        double tx = -m[12], ty = -m[13], tz = -m[14];
        double x = (tx * (e * i - f * h) + ty * (c * h - b * i) + tz * (b * f - c * e)) / det;
        double y = (tx * (f * g - d * i) + ty * (a * i - c * g) + tz * (c * d - a * f)) / det;
        double z = (tx * (d * h - e * g) + ty * (b * g - a * h) + tz * (a * e - b * d)) / det;
        COVER.eye(manager.renderPosX + x, manager.renderPosY + y, manager.renderPosZ + z);
        return true;
    }

    private static boolean solid(int x, int y, int z) {
        if (y < 0 || y > 255) {
            return false;
        }
        Chunk chunk = (Chunk) ClientChunks.chunkAt(world, x >> 4, z >> 4);
        ExtendedBlockStorage section = chunk.getBlockStorageArray()[y >> 4];
        if (section == null) {
            return false;
        }
        int state = section.getData()[(y & 15) << 8 | (z & 15) << 4 | x & 15];
        byte known = solidState[state];
        return known == 0 ? learn(state) : known == 1;
    }

    /**
     * A whole opaque cube, in the game and in the model of the resource packs in use (one may give
     * a cube a model with openings); leaves change with the graphics option: never.
     */
    private static boolean learn(int id) {
        IBlockState state = Block.BLOCK_STATE_IDS.getByValue(id);
        Block block = state == null ? null : state.getBlock();
        boolean solid =
                block != null
                        && !(block instanceof BlockLeavesBase)
                        && block.isOpaqueCube()
                        && block.isFullCube()
                        && block.getRenderType() == 3
                        && closed(state);
        solidState[id] = (byte) (solid ? 1 : 2);
        return solid;
    }

    /** Whether every model the state may show (some vary with the place) is closed. */
    private static boolean closed(IBlockState state) {
        IBakedModel model =
                Minecraft.getMinecraft()
                        .getBlockRendererDispatcher()
                        .getBlockModelShapes()
                        .getModelForState(state);
        if (!(model instanceof WeightedBakedModel varied)) {
            return closed(model);
        }
        for (int i = 0; i < varied.totalWeight; i++) {
            // the game picks by the seed's bits from 16 up, modulo the total weight
            if (!closed(varied.getAlternativeModel((long) i << 16))) {
                return false;
            }
        }
        return true;
    }

    /** Whether the model has a quad over the whole of each of the six sides. */
    private static boolean closed(IBakedModel model) {
        for (EnumFacing side : EnumFacing.values()) {
            boolean whole = false;
            for (BakedQuad quad : model.getFaceQuads(side)) {
                whole |= whole(quad.getVertexData());
            }
            if (!whole) {
                return false;
            }
        }
        return true;
    }

    /** Whether the quad goes from edge to edge of the block on two axes. */
    private static boolean whole(int[] vertices) {
        int stride = vertices.length / 4;
        int full = 0;
        for (int axis = 0; axis < 3; axis++) {
            float min = 1.0F;
            float max = 0.0F;
            for (int v = 0; v < 4; v++) {
                float at = Float.intBitsToFloat(vertices[v * stride + axis]);
                min = Math.min(min, at);
                max = Math.max(max, at);
            }
            if (min < 1.0e-3F && max > 0.999F) {
                full++;
            }
        }
        return full == 2;
    }

    private static void stats(boolean skip) {
        asked++;
        if (skip) {
            skipped++;
        }
        long now = System.nanoTime();
        if (now - statsAt > 5_000_000_000L) {
            if (statsAt != 0L) {
                Log.info(
                        "entities",
                        "behind walls: "
                                + skipped
                                + " of "
                                + asked
                                + " draws skipped, "
                                + searches
                                + " searches");
            }
            statsAt = now;
            asked = 0;
            skipped = 0;
            searches = 0;
        }
    }
}
