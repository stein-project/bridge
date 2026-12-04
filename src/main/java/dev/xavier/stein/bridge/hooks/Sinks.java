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
 * Several listeners as one (see {@link SinksBase} for the rules): the world, input and network
 * points.
 */
final class Sinks extends SinksScreen {

    /** Failures printed per listener (and by {@code GameHooks}); the rest are silent. */
    static final int MAX_REPORTED_FAILURES = 20;

    Sinks(List<HookSink> sinks) {
        super(sinks);
    }

    @Override
    public void keyInput() {
        for (int i = 0; i < sinks.length; i++) {
            try {
                sinks[i].keyInput();
            } catch (Throwable e) {
                fail(i, "keyInput", e);
            }
        }
    }

    @Override
    public void mouseInput() {
        for (int i = 0; i < sinks.length; i++) {
            try {
                sinks[i].mouseInput();
            } catch (Throwable e) {
                fail(i, "mouseInput", e);
            }
        }
    }

    @Override
    public void joinGame() {
        for (int i = 0; i < sinks.length; i++) {
            try {
                sinks[i].joinGame();
            } catch (Throwable e) {
                fail(i, "joinGame", e);
            }
        }
    }

    @Override
    public boolean mouseWheel(int wheel) {
        for (int i = 0; i < sinks.length; i++) {
            try {
                if (sinks[i].mouseWheel(wheel)) {
                    return true;
                }
            } catch (Throwable e) {
                fail(i, "mouseWheel", e);
            }
        }
        return false;
    }

    @Override
    public boolean attackEntity(Object target) {
        for (int i = 0; i < sinks.length; i++) {
            try {
                if (sinks[i].attackEntity(target)) {
                    return true;
                }
            } catch (Throwable e) {
                fail(i, "attackEntity", e);
            }
        }
        return false;
    }

    @Override
    public boolean interactEntity(Object target) {
        for (int i = 0; i < sinks.length; i++) {
            try {
                if (sinks[i].interactEntity(target)) {
                    return true;
                }
            } catch (Throwable e) {
                fail(i, "interactEntity", e);
            }
        }
        return false;
    }

    @Override
    public boolean windowClick(int windowId, int slot, int button, int mode) {
        for (int i = 0; i < sinks.length; i++) {
            try {
                if (sinks[i].windowClick(windowId, slot, button, mode)) {
                    return true;
                }
            } catch (Throwable e) {
                fail(i, "windowClick", e);
            }
        }
        return false;
    }

    @Override
    public void slotChanged(int windowId, int slot, Object stack) {
        for (int i = 0; i < sinks.length; i++) {
            try {
                sinks[i].slotChanged(windowId, slot, stack);
            } catch (Throwable e) {
                fail(i, "slotChanged", e);
            }
        }
    }

    @Override
    public void windowItems(int windowId) {
        for (int i = 0; i < sinks.length; i++) {
            try {
                sinks[i].windowItems(windowId);
            } catch (Throwable e) {
                fail(i, "windowItems", e);
            }
        }
    }

    @Override
    public boolean entityHurt(Object entity) {
        for (int i = 0; i < sinks.length; i++) {
            try {
                if (sinks[i].entityHurt(entity)) {
                    return true;
                }
            } catch (Throwable e) {
                fail(i, "entityHurt", e);
            }
        }
        return false;
    }

    @Override
    public void entityDeath(Object entity) {
        for (int i = 0; i < sinks.length; i++) {
            try {
                sinks[i].entityDeath(entity);
            } catch (Throwable e) {
                fail(i, "entityDeath", e);
            }
        }
    }

    @Override
    public void healthChanged(
            Object entity,
            float oldHealth,
            float newHealth,
            float oldAbsorption,
            float newAbsorption) {
        for (int i = 0; i < sinks.length; i++) {
            try {
                sinks[i].healthChanged(entity, oldHealth, newHealth, oldAbsorption, newAbsorption);
            } catch (Throwable e) {
                fail(i, "healthChanged", e);
            }
        }
    }

    @Override
    public void customPayload(String channel, byte[] data) {
        for (int i = 0; i < sinks.length; i++) {
            try {
                sinks[i].customPayload(channel, data);
            } catch (Throwable e) {
                fail(i, "customPayload", e);
            }
        }
    }

    @Override
    public void worldChanged(Object previous, Object world) {
        for (int i = 0; i < sinks.length; i++) {
            try {
                sinks[i].worldChanged(previous, world);
            } catch (Throwable e) {
                fail(i, "worldChanged", e);
            }
        }
    }

    @Override
    public void chunkLoaded(Object chunk) {
        for (int i = 0; i < sinks.length; i++) {
            try {
                sinks[i].chunkLoaded(chunk);
            } catch (Throwable e) {
                fail(i, "chunkLoaded", e);
            }
        }
    }

    @Override
    public void chunkUnloaded(Object chunk) {
        for (int i = 0; i < sinks.length; i++) {
            try {
                sinks[i].chunkUnloaded(chunk);
            } catch (Throwable e) {
                fail(i, "chunkUnloaded", e);
            }
        }
    }

    @Override
    public void entityAdded(Object entity) {
        for (int i = 0; i < sinks.length; i++) {
            try {
                sinks[i].entityAdded(entity);
            } catch (Throwable e) {
                fail(i, "entityAdded", e);
            }
        }
    }

    @Override
    public void entityRemoved(Object entity) {
        for (int i = 0; i < sinks.length; i++) {
            try {
                sinks[i].entityRemoved(entity);
            } catch (Throwable e) {
                fail(i, "entityRemoved", e);
            }
        }
    }

    @Override
    public boolean keyInputPre() {
        for (int i = 0; i < sinks.length; i++) {
            try {
                if (sinks[i].keyInputPre()) {
                    return true;
                }
            } catch (Throwable e) {
                fail(i, "keyInputPre", e);
            }
        }
        return false;
    }

    @Override
    public boolean mouseInputPre() {
        for (int i = 0; i < sinks.length; i++) {
            try {
                if (sinks[i].mouseInputPre()) {
                    return true;
                }
            } catch (Throwable e) {
                fail(i, "mouseInputPre", e);
            }
        }
        return false;
    }

    @Override
    public void mouseLook(LookTurn turn) {
        for (int i = 0; i < sinks.length; i++) {
            try {
                sinks[i].mouseLook(turn);
            } catch (Throwable e) {
                fail(i, "mouseLook", e);
            }
        }
    }

    @Override
    public void movementInput(Object input) {
        for (int i = 0; i < sinks.length; i++) {
            try {
                sinks[i].movementInput(input);
            } catch (Throwable e) {
                fail(i, "movementInput", e);
            }
        }
    }

    @Override
    public int hotbarSelect(int previous, int slot) {
        for (int i = 0; i < sinks.length && slot != previous; i++) {
            try {
                slot = sinks[i].hotbarSelect(previous, slot);
            } catch (Throwable e) {
                fail(i, "hotbarSelect", e);
            }
        }
        return slot;
    }

    /** On the network thread: no state here besides the error counter. */
    @Override
    public boolean packetIn(Object packet) {
        for (int i = 0; i < sinks.length; i++) {
            try {
                if (sinks[i].packetIn(packet)) {
                    return true;
                }
            } catch (Throwable e) {
                fail(i, "packetIn", e);
            }
        }
        return false;
    }

    @Override
    public Object packetOut(Object packet) {
        for (int i = 0; i < sinks.length && packet != null; i++) {
            try {
                packet = sinks[i].packetOut(packet);
            } catch (Throwable e) {
                fail(i, "packetOut", e);
            }
        }
        return packet;
    }

    @Override
    public boolean interactBlock(boolean right, Object pos, Object face) {
        for (int i = 0; i < sinks.length; i++) {
            try {
                if (sinks[i].interactBlock(right, pos, face)) {
                    return true;
                }
            } catch (Throwable e) {
                fail(i, "interactBlock", e);
            }
        }
        return false;
    }

    @Override
    public boolean useItem(Object stack) {
        for (int i = 0; i < sinks.length; i++) {
            try {
                if (sinks[i].useItem(stack)) {
                    return true;
                }
            } catch (Throwable e) {
                fail(i, "useItem", e);
            }
        }
        return false;
    }

    @Override
    public void livingUpdate(Object player, boolean post) {
        for (int i = 0; i < sinks.length; i++) {
            try {
                sinks[i].livingUpdate(player, post);
            } catch (Throwable e) {
                fail(i, "livingUpdate", e);
            }
        }
    }

    @Override
    public void playerMove(Object player) {
        for (int i = 0; i < sinks.length; i++) {
            try {
                sinks[i].playerMove(player);
            } catch (Throwable e) {
                fail(i, "playerMove", e);
            }
        }
    }

    @Override
    public boolean missPenalty() {
        for (int i = 0; i < sinks.length; i++) {
            try {
                if (sinks[i].missPenalty()) {
                    return true;
                }
            } catch (Throwable e) {
                fail(i, "missPenalty", e);
            }
        }
        return false;
    }

    @Override
    public int hitSlowdown() {
        int keep = 0;
        for (int i = 0; i < sinks.length; i++) {
            try {
                keep |= sinks[i].hitSlowdown();
            } catch (Throwable e) {
                fail(i, "hitSlowdown", e);
            }
        }
        return keep;
    }
}
