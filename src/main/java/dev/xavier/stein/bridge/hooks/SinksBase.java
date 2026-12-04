/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.bridge.hooks;

import dev.xavier.stein.bridge.core.Log;

import java.util.List;

/**
 * Several listeners as one: the Bridge has its own (the visual options, {@code
 * dev.xavier.stein.bridge.lens.Lens}) and the Stein Loader registers its own when installed.
 *
 * <p>Each one receives the event in classpath order. In the hooks that return a value, one's output
 * is the next one's input (the last value is what the game uses); in the ones that cancel, the
 * first to cancel ends it — the following ones do not even see the event, as would happen with the
 * game's screen. An error in one listener does not take the event away from the others: it goes to
 * the log, up to twenty times per listener.
 *
 * <p>Split by area only for size: this class holds the listeners, the error log and the lifecycle,
 * frame and drawing points; {@link SinksScreen} the screens, chat, tooltips and HUD; {@link Sinks},
 * the one built, the world, input and network. {@code SinksCoverage} (bridge/test) checks that
 * every {@link HookSink} method is forwarded, so a new hook cannot silently drop events when there
 * are two listeners.
 */
abstract class SinksBase implements HookSink {

    final HookSink[] sinks;
    private final int[] failures;

    SinksBase(List<HookSink> sinks) {
        this.sinks = sinks.toArray(new HookSink[0]);
        this.failures = new int[this.sinks.length];
    }

    // Throwable on purpose: a listener's Error must not take the game down either. The counter
    // may race between the network thread (packetIn) and the game thread: it only caps the log.
    final void fail(int i, String event, Throwable e) {
        if (failures[i]++ < Sinks.MAX_REPORTED_FAILURES) {
            Log.error("hooks", "error in " + sinks[i].getClass().getName() + "." + event, e);
        }
    }

    @Override
    public void beforeStartGame() {
        for (int i = 0; i < sinks.length; i++) {
            try {
                sinks[i].beforeStartGame();
            } catch (Throwable e) {
                fail(i, "beforeStartGame", e);
            }
        }
    }

    @Override
    public void afterStartGame() {
        for (int i = 0; i < sinks.length; i++) {
            try {
                sinks[i].afterStartGame();
            } catch (Throwable e) {
                fail(i, "afterStartGame", e);
            }
        }
    }

    @Override
    public void tickEnd() {
        for (int i = 0; i < sinks.length; i++) {
            try {
                sinks[i].tickEnd();
            } catch (Throwable e) {
                fail(i, "tickEnd", e);
            }
        }
    }

    @Override
    public void frameEnd() {
        for (int i = 0; i < sinks.length; i++) {
            try {
                sinks[i].frameEnd();
            } catch (Throwable e) {
                fail(i, "frameEnd", e);
            }
        }
    }

    @Override
    public float fov(float fov, float partialTicks, boolean useFovSetting) {
        for (int i = 0; i < sinks.length; i++) {
            try {
                fov = sinks[i].fov(fov, partialTicks, useFovSetting);
            } catch (Throwable e) {
                fail(i, "fov", e);
            }
        }
        return fov;
    }

    @Override
    public float fovModifier(float modifier) {
        for (int i = 0; i < sinks.length; i++) {
            try {
                modifier = sinks[i].fovModifier(modifier);
            } catch (Throwable e) {
                fail(i, "fovModifier", e);
            }
        }
        return modifier;
    }

    @Override
    public void textureStitch(Object textureMap) {
        for (int i = 0; i < sinks.length; i++) {
            try {
                sinks[i].textureStitch(textureMap);
            } catch (Throwable e) {
                fail(i, "textureStitch", e);
            }
        }
    }

    @Override
    public void modelsReloaded() {
        for (int i = 0; i < sinks.length; i++) {
            try {
                sinks[i].modelsReloaded();
            } catch (Throwable e) {
                fail(i, "modelsReloaded", e);
            }
        }
    }

    @Override
    public Object itemModel(Object stack, Object model) {
        for (int i = 0; i < sinks.length; i++) {
            try {
                model = sinks[i].itemModel(stack, model);
            } catch (Throwable e) {
                fail(i, "itemModel", e);
            }
        }
        return model;
    }

    @Override
    public Object armorTexture(Object stack, int layer, String overlay, Object location) {
        for (int i = 0; i < sinks.length; i++) {
            try {
                location = sinks[i].armorTexture(stack, layer, overlay, location);
            } catch (Throwable e) {
                fail(i, "armorTexture", e);
            }
        }
        return location;
    }

    /**
     * On the chunk building threads: several at once, with no state here besides the error counter.
     */
    @Override
    public Object blockModel(Object world, Object state, Object pos, Object model) {
        for (int i = 0; i < sinks.length; i++) {
            try {
                model = sinks[i].blockModel(world, state, pos, model);
            } catch (Throwable e) {
                fail(i, "blockModel", e);
            }
        }
        return model;
    }

    @Override
    public void entityLook(Object entity, EntityLook out) {
        for (int i = 0; i < sinks.length && out.visibility != EntityLook.HIDDEN; i++) {
            try {
                sinks[i].entityLook(entity, out);
            } catch (Throwable e) {
                fail(i, "entityLook", e);
            }
        }
    }

    @Override
    public void itemLook(Object stack, ItemLook out) {
        for (int i = 0; i < sinks.length; i++) {
            try {
                sinks[i].itemLook(stack, out);
            } catch (Throwable e) {
                fail(i, "itemLook", e);
            }
        }
    }

    @Override
    public void frameLook(FrameLook out) {
        for (int i = 0; i < sinks.length; i++) {
            try {
                sinks[i].frameLook(out);
            } catch (Throwable e) {
                fail(i, "frameLook", e);
            }
        }
    }

    @Override
    public void worldLayer(int layer, float partialTicks) {
        for (int i = 0; i < sinks.length; i++) {
            try {
                sinks[i].worldLayer(layer, partialTicks);
            } catch (Throwable e) {
                fail(i, "worldLayer", e);
            }
        }
    }

    @Override
    public boolean hideGameHitbox(Object entity) {
        for (int i = 0; i < sinks.length; i++) {
            try {
                if (sinks[i].hideGameHitbox(entity)) {
                    return true;
                }
            } catch (Throwable e) {
                fail(i, "hideGameHitbox", e);
            }
        }
        return false;
    }

    @Override
    public Object nametag(Object entity, Object name) {
        for (int i = 0; i < sinks.length; i++) {
            try {
                name = sinks[i].nametag(entity, name);
            } catch (Throwable e) {
                fail(i, "nametag", e);
            }
        }
        return name;
    }

    @Override
    public Object playSound(Object sound) {
        for (int i = 0; i < sinks.length && sound != null; i++) {
            try {
                sound = sinks[i].playSound(sound);
            } catch (Throwable e) {
                fail(i, "playSound", e);
            }
        }
        return sound;
    }

    @Override
    public void tickStart() {
        for (int i = 0; i < sinks.length; i++) {
            try {
                sinks[i].tickStart();
            } catch (Throwable e) {
                fail(i, "tickStart", e);
            }
        }
    }

    @Override
    public void frameStart() {
        for (int i = 0; i < sinks.length; i++) {
            try {
                sinks[i].frameStart();
            } catch (Throwable e) {
                fail(i, "frameStart", e);
            }
        }
    }

    @Override
    public void cameraSetup(CameraAngles angles) {
        for (int i = 0; i < sinks.length; i++) {
            try {
                sinks[i].cameraSetup(angles);
            } catch (Throwable e) {
                fail(i, "cameraSetup", e);
            }
        }
    }

    @Override
    public float hurtCamera(float angle) {
        for (int i = 0; i < sinks.length; i++) {
            try {
                angle = sinks[i].hurtCamera(angle);
            } catch (Throwable e) {
                fail(i, "hurtCamera", e);
            }
        }
        return angle;
    }

    @Override
    public boolean viewBobbing() {
        for (int i = 0; i < sinks.length; i++) {
            try {
                if (sinks[i].viewBobbing()) {
                    return true;
                }
            } catch (Throwable e) {
                fail(i, "viewBobbing", e);
            }
        }
        return false;
    }

    @Override
    public boolean handDraw(float partialTicks) {
        for (int i = 0; i < sinks.length; i++) {
            try {
                if (sinks[i].handDraw(partialTicks)) {
                    return true;
                }
            } catch (Throwable e) {
                fail(i, "handDraw", e);
            }
        }
        return false;
    }

    @Override
    public boolean particleSpawn(Object particle) {
        for (int i = 0; i < sinks.length; i++) {
            try {
                if (sinks[i].particleSpawn(particle)) {
                    return true;
                }
            } catch (Throwable e) {
                fail(i, "particleSpawn", e);
            }
        }
        return false;
    }
}
