/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.bridge.hooks;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.client.particle.EffectRenderer;
import net.minecraft.client.particle.EntityFX;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.BlockPos;
import net.minecraft.world.IWorldAccess;
import net.minecraft.world.chunk.Chunk;

/**
 * The world side of {@link GameHooks} for the typed events: the client world changing, chunks
 * arriving and leaving, entities joining and leaving, particles being added.
 *
 * <p>Entities are seen through a world listener (the game's own IWorldAccess, the same interface
 * the renderer uses) that joins each client world as it is set, before the player spawns in it: no
 * patcher rule on the entity list, and nothing at all while nobody listens.
 */
final class GameHooksWorld implements IWorldAccess {

    private static final GameHooksWorld LISTENER = new GameHooksWorld();

    /** The world of the last announcement. */
    private static WorldClient last;

    private GameHooksWorld() {}

    /**
     * After every Minecraft.loadWorld (and inside it, as soon as the renderer has the new world):
     * announces a change once, and joins the new world as its listener.
     */
    static void worldChanged() {
        WorldClient now = Minecraft.getMinecraft().theWorld;
        if (now == last) {
            return;
        }
        WorldClient was = last;
        last = now;
        GameHooksInput.worldChanged();
        if (now != null) {
            now.addWorldAccess(LISTENER);
        }
        if (HookWanted.world && GameHooks.SINK != null) {
            try {
                GameHooks.SINK.worldChanged(was, now);
            } catch (Throwable e) {
                GameHooks.fail("worldChanged", e);
            }
        }
    }

    /** A chunk's data was just filled in (ChunkPrepare.fill, from the two chunk packets). */
    static void chunkFilled(Object chunk) {
        if (HookWanted.chunks && GameHooks.SINK != null) {
            try {
                GameHooks.SINK.chunkLoaded(chunk);
            } catch (Throwable e) {
                GameHooks.fail("chunkLoaded", e);
            }
        }
    }

    /** In place of Chunk.onChunkUnload in ChunkProviderClient.unloadChunk. */
    static void chunkUnload(Object chunk) {
        if (HookWanted.chunks && GameHooks.SINK != null) {
            try {
                GameHooks.SINK.chunkUnloaded(chunk);
            } catch (Throwable e) {
                GameHooks.fail("chunkUnloaded", e);
            }
        }
        ((Chunk) chunk).onChunkUnload();
    }

    /** In place of every EffectRenderer.addEffect: a listener can keep a particle out. */
    static void addEffect(Object renderer, Object particle) {
        if (HookWanted.particles && GameHooks.SINK != null) {
            try {
                if (GameHooks.SINK.particleSpawn(particle)) {
                    return;
                }
            } catch (Throwable e) {
                GameHooks.fail("particleSpawn", e);
            }
        }
        ((EffectRenderer) renderer).addEffect((EntityFX) particle);
    }

    // ---- IWorldAccess: only the entity notices are used ----

    @Override
    public void onEntityAdded(Entity entity) {
        if (HookWanted.entities && GameHooks.SINK != null) {
            try {
                GameHooks.SINK.entityAdded(entity);
            } catch (Throwable e) {
                GameHooks.fail("entityAdded", e);
            }
        }
    }

    @Override
    public void onEntityRemoved(Entity entity) {
        if (HookWanted.entities && GameHooks.SINK != null) {
            try {
                GameHooks.SINK.entityRemoved(entity);
            } catch (Throwable e) {
                GameHooks.fail("entityRemoved", e);
            }
        }
    }

    @Override
    public void markBlockForUpdate(BlockPos pos) {}

    @Override
    public void notifyLightSet(BlockPos pos) {}

    @Override
    public void markBlockRangeForRenderUpdate(int x1, int y1, int z1, int x2, int y2, int z2) {}

    @Override
    public void playSound(String sound, double x, double y, double z, float volume, float pitch) {}

    @Override
    public void playSoundToNearExcept(
            EntityPlayer except,
            String sound,
            double x,
            double y,
            double z,
            float volume,
            float pitch) {}

    @Override
    public void spawnParticle(
            int id,
            boolean ignoreRange,
            double x,
            double y,
            double z,
            double dx,
            double dy,
            double dz,
            int... args) {}

    @Override
    public void playRecord(String record, BlockPos pos) {}

    @Override
    public void broadcastSound(int id, BlockPos pos, int data) {}

    @Override
    public void playAuxSFX(EntityPlayer player, int type, BlockPos pos, int data) {}

    @Override
    public void sendBlockBreakProgress(int breakerId, BlockPos pos, int progress) {}
}
