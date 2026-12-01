/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.bridge.hooks;

import dev.xavier.stein.gfx.SteinGlTrack;

import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderGlobal;
import net.minecraft.client.renderer.block.model.ItemCameraTransforms;
import net.minecraft.client.renderer.entity.RenderItem;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.util.MovingObjectPosition;

/**
 * The call sites of the drawing descriptions that need the game's types: where an item's context is
 * announced ({@link ItemLooks}), and the block highlight ({@link FrameLook}). The bodies of those
 * {@code GameHooks} entry points live here.
 */
final class GameHooksDraw {

    private GameHooksDraw() {}

    /** getItemModel inside RenderItem.renderItemIntoGUI: a screen slot. */
    static Object itemModelGui(Object mesher, Object stack) {
        ItemLooks.expect(ItemLook.CTX_GUI);
        return GameHooksRender.itemModel(mesher, stack);
    }

    /** getItemModel inside RenderEntityItem.doRender: a dropped item. */
    static Object itemModelGround(Object mesher, Object stack) {
        ItemLooks.expect(ItemLook.CTX_GROUND);
        return GameHooksRender.itemModel(mesher, stack);
    }

    /**
     * RenderItem.renderItemModelForEntity inside ItemRenderer.renderItem: an entity's hand, the
     * first or the third person from the transform the game passes.
     */
    static void itemForEntity(Object renderItem, Object stack, Object entity, Object type) {
        ItemCameraTransforms.TransformType t = (ItemCameraTransforms.TransformType) type;
        ItemLooks.expect(
                t == ItemCameraTransforms.TransformType.FIRST_PERSON
                        ? ItemLook.CTX_FIRST_PERSON
                        : ItemLook.CTX_THIRD_PERSON);
        ((RenderItem) renderItem)
                .renderItemModelForEntity((ItemStack) stack, (EntityLivingBase) entity, t);
    }

    /**
     * In place of RenderGlobal.drawSelectionBox in renderWorldPass: no highlight at all when a
     * listener hides it; otherwise the game's, whose color and line width go through the two hooks
     * below.
     */
    static void blockHighlight(
            Object renderGlobal, Object player, Object hit, int pass, float partialTicks) {
        if (FrameLook.highlight() && !FrameLook.highlightShown()) {
            return;
        }
        ((RenderGlobal) renderGlobal)
                .drawSelectionBox(
                        (EntityPlayer) player, (MovingObjectPosition) hit, pass, partialTicks);
    }

    /** GlStateManager.color inside drawSelectionBox (black at 40% in the game). */
    static void highlightColor(float r, float g, float b, float a) {
        if (FrameLook.highlight()) {
            int c = FrameLook.highlightColor();
            GlStateManager.color(
                    (c >> 16 & 255) / 255.0F,
                    (c >> 8 & 255) / 255.0F,
                    (c & 255) / 255.0F,
                    (c >>> 24) / 255.0F);
            return;
        }
        GlStateManager.color(r, g, b, a);
    }

    /**
     * GL11.glLineWidth inside drawSelectionBox (2 in the game), through the line tracking every
     * other glLineWidth of the game goes through.
     */
    static void highlightWidth(float width) {
        SteinGlTrack.glLineWidth(FrameLook.highlight() ? FrameLook.highlightWidth() : width);
    }
}
