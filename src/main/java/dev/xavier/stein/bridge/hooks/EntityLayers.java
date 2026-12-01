/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.bridge.hooks;

import dev.xavier.stein.bridge.engine.ArmorGlint;
import dev.xavier.stein.bridge.engine.ModelFixes;
import dev.xavier.stein.bridge.engine.OldAnimations;
import dev.xavier.stein.gfx.SteinGameState;

import net.minecraft.client.renderer.entity.RendererLivingEntity;
import net.minecraft.client.renderer.entity.layers.LayerCape;
import net.minecraft.client.renderer.entity.layers.LayerCustomHead;
import net.minecraft.client.renderer.entity.layers.LayerHeldItem;
import net.minecraft.client.renderer.entity.layers.LayerRenderer;
import net.minecraft.entity.EntityLivingBase;

import java.util.List;

/**
 * RendererLivingEntity.renderLayers without the layers an {@link EntityLook} leaves out: the held
 * item, the cape, and the block or skull on the head with the helmet. The armor pieces go out one
 * by one elsewhere ({@code Visuals.renderArmorPiece}), so the armor layer itself still runs.
 *
 * <p>The loop is the patched game's (patcher/redirects-*.tsv inside renderLayers): the color that
 * combines with the damage red through {@link OldAnimations#combineTextures}, the brightness
 * through {@link SteinGameState}, the depth write restored by {@link ModelFixes#afterLayer} and the
 * armor glint flushed by {@link ArmorGlint#flushDeferred} after each layer. Used only when a part
 * is left out; otherwise the game's own method runs.
 */
final class EntityLayers {

    /** The parts this loop leaves out (the armor slots are handled per piece). */
    static final int LAYER_PARTS =
            EntityLook.PART_HELD_ITEM | EntityLook.PART_CAPE | EntityLook.PART_HELMET;

    private EntityLayers() {}

    @SuppressWarnings({"unchecked", "rawtypes"})
    static void render(
            Object renderer,
            Object entity,
            int hidden,
            float limbSwing,
            float limbSwingAmount,
            float partialTicks,
            float ageInTicks,
            float netHeadYaw,
            float headPitch,
            float scale) {
        RendererLivingEntity r = (RendererLivingEntity) renderer;
        EntityLivingBase living = (EntityLivingBase) entity;
        List<?> layers = r.layerRenderers;
        for (int i = 0; i < layers.size(); i++) {
            LayerRenderer layer = (LayerRenderer) layers.get(i);
            if (skipped(layer, hidden)) {
                continue;
            }
            boolean bright =
                    SteinGameState.setBrightness(
                            r, living, partialTicks, OldAnimations.combineTextures(layer));
            try {
                layer.doRenderLayer(
                        living,
                        limbSwing,
                        limbSwingAmount,
                        partialTicks,
                        ageInTicks,
                        netHeadYaw,
                        headPitch,
                        scale);
                ModelFixes.afterLayer();
                ArmorGlint.flushDeferred();
            } finally {
                if (bright) {
                    SteinGameState.unsetBrightness(r);
                }
            }
        }
    }

    private static boolean skipped(Object layer, int hidden) {
        return (hidden & EntityLook.PART_HELD_ITEM) != 0 && layer instanceof LayerHeldItem
                || (hidden & EntityLook.PART_CAPE) != 0 && layer instanceof LayerCape
                || (hidden & EntityLook.PART_HELMET) != 0 && layer instanceof LayerCustomHead;
    }
}
