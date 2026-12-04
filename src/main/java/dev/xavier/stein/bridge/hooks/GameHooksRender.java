/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.bridge.hooks;

import dev.xavier.stein.bridge.bench.BenchZones;
import dev.xavier.stein.bridge.engine.ArmorTextures;
import dev.xavier.stein.bridge.engine.RenderCheck;
import dev.xavier.stein.bridge.showcase.Showcase;
import dev.xavier.stein.gfx.SteinOpaqueCutout;

import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.client.renderer.BlockModelRenderer;
import net.minecraft.client.renderer.EntityRenderer;
import net.minecraft.client.renderer.ItemModelMesher;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.entity.layers.LayerArmorBase;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.client.resources.model.IBakedModel;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.item.ItemStack;
import net.minecraft.util.BlockPos;
import net.minecraft.util.ResourceLocation;
import net.minecraft.world.IBlockAccess;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The frame and resource side of {@link GameHooks}: the camera (field of view, smooth camera),
 * partial ticks, the end of the world pass, the texture atlas and its sprite index, block and item
 * models, and the armor texture. The bodies of the {@code GameHooks} entry points live here.
 *
 * <p>{@code GameHooks} forces this class to initialise from its own static initializer.
 */
final class GameHooksRender {

    /** Floats per sprite in {@link SpriteIndex#rects}: minU, maxU, minV, maxV. */
    private static final int SPRITE_RECT_FLOATS = 4;

    // The fields the patcher adds to ItemStack do not exist in the game's own classes (nor in the
    // readable-name jar the Bridge compiles against), so this one is reached by VarHandle.
    private static final VarHandle ITEM_DATA; // ItemStack.sbModData (field created by the patcher)

    static {
        try {
            ITEM_DATA =
                    MethodHandles.privateLookupIn(ItemStack.class, MethodHandles.lookup())
                            .findVarHandle(ItemStack.class, "sbModData", Object.class);
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private GameHooksRender() {}

    /** Forces this class to initialise: {@code GameHooks} calls it from its static initializer. */
    static void init() {}

    /**
     * In place of getFOVModifier(pt, useFOVSetting) in EntityRenderer: the frame's field of view
     * (world, with the player's option; or hand, 70), which the listener can change.
     */
    static float fov(Object renderer, float partialTicks, boolean useFovSetting) {
        float f = ((EntityRenderer) renderer).getFOVModifier(partialTicks, useFovSetting);
        // the video settings' showcase is not the player's view: no zoom
        if (GameHooks.SINK != null && !Showcase.active()) {
            try {
                f = GameHooks.SINK.fov(f, partialTicks, useFovSetting);
            } catch (Throwable e) {
                GameHooks.fail("fov", e);
            }
            if (useFovSetting) {
                GameHooksCamera.worldFov(f);
            }
        }
        if (useFovSetting) {
            worldFov = f;
        }
        return f;
    }

    /**
     * The vertical field of view of the last world projection, in degrees (the one with the
     * player's FOV setting, after the mods' zoom): what turns a size in pixels into blocks.
     */
    private static float worldFov = 70;

    /** See {@link #worldFov}. */
    static float worldFov() {
        return worldFov;
    }

    /**
     * In place of the player's getFovModifier() in EntityRenderer.updateFovModifierHand: the FOV
     * factor from speed and from the bow, which the game smooths every tick and the listener can
     * change.
     */
    static float fovModifier(Object player) {
        float f = ((AbstractClientPlayer) player).getFovModifier();
        if (GameHooks.SINK != null) {
            try {
                return GameHooks.SINK.fovModifier(f);
            } catch (Throwable e) {
                GameHooks.fail("fovModifier", e);
            }
        }
        return f;
    }

    /**
     * In place of loadTextureAtlas in TextureMap.loadSprites (on every resource reload, with the
     * models' textures already registered): the listener registers its own before the stitching.
     * Around it, Stein GFX notes which textures are fully opaque ({@link SteinOpaqueCutout}).
     */
    static void loadTextureAtlas(Object map, Object resourceManager) {
        if (GameHooks.SINK != null) {
            try {
                GameHooks.SINK.textureStitch(map);
            } catch (Throwable e) {
                GameHooks.fail("textureStitch", e);
            }
        }
        SteinOpaqueCutout.beginStitch();
        ((TextureMap) map).loadTextureAtlas((IResourceManager) resourceManager);
        SteinOpaqueCutout.endStitch(map);
    }

    /**
     * In place of completeResourceLocation(loc, n) in loadTextureAtlas: an atlas texture with a
     * path under mcpatcher/ or optifine/ — those of the resource packs' custom texture formats,
     * such as the per-enchantment item ones — comes from assets/&lt;domain&gt;/&lt;path&gt;.png,
     * without the textures/ prefix, as that pack format expects. The others stay the same.
     */
    static Object spriteLocation(Object map, Object location, int mip) {
        ResourceLocation loc = (ResourceLocation) location;
        if (mip == 0) {
            String path = loc.getResourcePath();
            if (path.startsWith("mcpatcher/") || path.startsWith("optifine/")) {
                return new ResourceLocation(loc.getResourceDomain(), path + ".png");
            }
        }
        return ((TextureMap) map).completeResourceLocation(loc, mip);
    }

    /**
     * After ModelManager.onResourceManagerReload: models and atlas ready (the point to swap in
     * custom models).
     */
    static void modelsReloaded() {
        try {
            // Before the mods: Game.spriteAt already holds in their onModelsReloaded.
            indexSprites();
        } catch (Throwable e) {
            GameHooks.fail("indexSprites", e);
        }
        if (GameHooks.SINK != null) {
            try {
                GameHooks.SINK.modelsReloaded();
            } catch (Throwable e) {
                GameHooks.fail("modelsReloaded", e);
            }
        }
    }

    /**
     * End of the drawn world: after the translucent layer (the disableFog that closes it, in
     * EntityRenderer.renderWorldPass), before the upper clouds and the hand, where mods draw their
     * own world overlays. The matrix is the camera's.
     */
    static void renderWorld() {
        // the showcase's world is not the game's: mods draw nothing in it
        if (GameHooks.SINK != null && !Showcase.active()) {
            BenchZones.begin(BenchZones.MODS_WORLD);
            WorldLayers.afterTranslucent();
            BenchZones.end(BenchZones.MODS_WORLD);
        }
        // The list of drawn entities lives until the end of the frame (GameHooks.frameEnd), so
        // every world layer, the last and the hand's included, sees it.
    }

    /** The field the patcher adds to Block, resolved on first use. */
    private static final class Blocks {
        static final VarHandle WATCHED; // Block.sbModelHook (field created by the patcher)

        static {
            try {
                WATCHED =
                        MethodHandles.privateLookupIn(Block.class, MethodHandles.lookup())
                                .findVarHandle(Block.class, "sbModelHook", boolean.class);
            } catch (ReflectiveOperationException e) {
                throw new ExceptionInInitializerError(e);
            }
        }
    }

    /** Atlas textures and their rectangles (u0, u1, v0, v1 per texture), swapped together. */
    private static final class SpriteIndex {
        final Object[] sprites;
        final float[] rects;

        SpriteIndex(Object[] sprites, float[] rects) {
            this.sprites = sprites;
            this.rects = rects;
        }
    }

    private static volatile SpriteIndex sprites = new SpriteIndex(new Object[0], new float[0]);

    /** Index of the block and item atlas textures, on every resource reload. */
    private static void indexSprites() {
        TextureMap map = Minecraft.getMinecraft().getTextureMapBlocks();
        Object[] found = map.mapUploadedSprites.values().toArray();
        float[] rects = new float[found.length * SPRITE_RECT_FLOATS];
        for (int i = 0; i < found.length; i++) {
            int k = i * SPRITE_RECT_FLOATS;
            TextureAtlasSprite sprite = (TextureAtlasSprite) found[i];
            rects[k] = sprite.getMinU();
            rects[k + 1] = sprite.getMaxU();
            rects[k + 2] = sprite.getMinV();
            rects[k + 3] = sprite.getMaxV();
        }
        sprites = new SpriteIndex(found, rects);
    }

    /** The atlas texture that contains (u, v), or null. Any thread. */
    static Object spriteAt(float u, float v) {
        SpriteIndex idx = sprites;
        float[] r = idx.rects;
        for (int i = 0; i < idx.sprites.length; i++) {
            int k = i * SPRITE_RECT_FLOATS;
            if (u >= r[k] && u < r[k + 1] && v >= r[k + 2] && v < r[k + 3]) {
                return idx.sprites[i];
            }
        }
        return null;
    }

    /**
     * Who marked each block (block -> sources), so one source unmarking (a resource reload, a
     * visual option turned off) never drops another's mark. Guarded by itself; rare (game thread).
     */
    private static final Map<Object, Set<Object>> WATCHERS = new IdentityHashMap<>();

    /**
     * Marks a block for the mods' blockModel (a field on the Block itself), or takes back this
     * source's mark: the block stays marked while any source keeps it.
     */
    static void watchBlockModel(Object source, Object block, boolean watched) {
        if (block == null) {
            return;
        }
        Object key = source == null ? "" : source;
        synchronized (WATCHERS) {
            Set<Object> by = WATCHERS.get(block);
            if (watched) {
                if (by == null) {
                    by = new HashSet<>();
                    WATCHERS.put(block, by);
                }
                by.add(key);
            } else if (by != null) {
                by.remove(key);
                if (by.isEmpty()) {
                    WATCHERS.remove(block);
                }
            }
            Blocks.WATCHED.set(block, WATCHERS.containsKey(block));
        }
    }

    /**
     * Takes back every mark of {@code source} (a mod turned off or removed).
     *
     * @return the blocks the source had marked, to mark them again when it comes back
     */
    static List<Object> unwatchAll(Object source) {
        List<Object> out = new ArrayList<>();
        Object key = source == null ? "" : source;
        synchronized (WATCHERS) {
            Iterator<Map.Entry<Object, Set<Object>>> it = WATCHERS.entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<Object, Set<Object>> e = it.next();
                if (e.getValue().remove(key)) {
                    out.add(e.getKey());
                    if (e.getValue().isEmpty()) {
                        it.remove();
                        Blocks.WATCHED.set(e.getKey(), false);
                    }
                }
            }
        }
        return out;
    }

    /**
     * In place of renderModel in BlockRendererDispatcher.renderBlock, on the chunk build threads: a
     * marked block passes the model through the mods; the others cost the read of the field.
     */
    static boolean blockModel(
            Object renderer,
            Object world,
            Object model,
            Object state,
            Object pos,
            Object worldRenderer) {
        Object finalModel = model;
        if (GameHooks.SINK != null
                && (boolean) Blocks.WATCHED.get(((IBlockState) state).getBlock())) {
            try {
                Object replacement = GameHooks.SINK.blockModel(world, state, pos, model);
                if (replacement == GameHooks.NO_BLOCK_MODEL) {
                    return false; // left out of the mesh
                }
                if (replacement != null) {
                    finalModel = replacement;
                }
            } catch (Throwable e) {
                GameHooks.fail("blockModel", e);
            }
        }
        return ((BlockModelRenderer) renderer)
                .renderModel(
                        (IBlockAccess) world,
                        (IBakedModel) finalModel,
                        (IBlockState) state,
                        (BlockPos) pos,
                        (WorldRenderer) worldRenderer);
    }

    /**
     * In place of ItemModelMesher.getItemModel(stack): the model of every drawn item (screen, hand,
     * ground, frame), which the listener can swap; then the frame's {@link ItemLook} of the stack
     * in the context the call site announced ({@link ItemLooks#expect}).
     */
    static Object itemModel(Object mesher, Object stack) {
        return ItemLooks.model(stack, gameItemModel(mesher, stack));
    }

    /** The model through the older hook only (the game's choice, swapped by a listener). */
    private static Object gameItemModel(Object mesher, Object stack) {
        Object model = ((ItemModelMesher) mesher).getItemModel((ItemStack) stack);
        Object chosen = model;
        if (GameHooks.SINK != null && stack != null) {
            try {
                Object m = GameHooks.SINK.itemModel(stack, model);
                if (m != null) {
                    chosen = m;
                }
            } catch (Throwable e) {
                GameHooks.fail("itemModel", e);
            }
        }
        if (RenderCheck.on()) {
            RenderCheck.model(stack, model, chosen);
        }
        return chosen;
    }

    /** The armor piece that renderLayer is drawing (only the render thread uses it). */
    private static Object armorStack;

    /**
     * In place of getCurrentArmor in LayerArmorBase.renderLayer: stores the piece for its texture.
     */
    static Object armorStack(Object layer, Object entity, int slot) {
        Object stack = ((LayerArmorBase) layer).getCurrentArmor((EntityLivingBase) entity, slot);
        armorStack = stack;
        return stack;
    }

    /**
     * In place of getArmorResource(item, leggings) in renderLayer: the piece's texture, which the
     * listener can swap.
     */
    static Object armorTexture(Object layer, Object item, boolean legs) {
        // The game's texture comes from ArmorTextures: the same ResourceLocation, without
        // String.format.
        return armorListener(ArmorTextures.resource(layer, item, legs, null), legs, null);
    }

    /** Likewise, the overlay layer (dyed leather). */
    static Object armorTextureOverlay(Object layer, Object item, boolean legs, Object overlay) {
        return armorListener(
                ArmorTextures.resource(layer, item, legs, (String) overlay),
                legs,
                (String) overlay);
    }

    private static Object armorListener(Object location, boolean legs, String overlay) {
        Object stack = armorStack;
        if (GameHooks.SINK != null && stack != null) {
            try {
                Object t = GameHooks.SINK.armorTexture(stack, legs ? 2 : 1, overlay, location);
                if (t != null) {
                    return t;
                }
            } catch (Throwable e) {
                GameHooks.fail("armorTexture", e);
            }
        }
        return location;
    }

    /**
     * The object a mod stored on this ItemStack (sbModData field, created by the patcher), or null.
     */
    static Object itemData(Object stack) {
        return (Object) ITEM_DATA.get(stack);
    }

    /** Stores a mod's object on this ItemStack. */
    static void setItemData(Object stack, Object value) {
        ITEM_DATA.set(stack, value);
    }

    /**
     * Zeroes the smooth camera filters of the EntityRenderer: whoever turns the smooth camera on
     * for a while (zoom) and then off leaves no leftover movement for the next time.
     */
    static void resetCameraSmoothing() {
        try {
            EntityRenderer r = Minecraft.getMinecraft().entityRenderer;
            if (r != null) {
                r.mouseFilterXAxis.reset();
                r.mouseFilterYAxis.reset();
            }
        } catch (Throwable e) {
            GameHooks.fail("resetCameraSmoothing", e);
        }
    }

    /** Fraction of the current tick, for whoever draws interpolated. */
    static float partialTicks() {
        try {
            return Minecraft.getMinecraft().timer.renderPartialTicks;
        } catch (Throwable e) {
            return 0.0F;
        }
    }
}
