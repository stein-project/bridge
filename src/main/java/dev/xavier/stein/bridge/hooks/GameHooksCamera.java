/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.bridge.hooks;

import dev.xavier.stein.bridge.engine.GLMatrix;

import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.renderer.ActiveRenderInfo;
import net.minecraft.client.renderer.EntityRenderer;
import net.minecraft.client.renderer.ItemRenderer;
import net.minecraft.client.renderer.RenderGlobal;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.MathHelper;

import org.lwjgl.input.Mouse;

/**
 * The camera side of {@link GameHooks} for a zoom (the Lens zoom): how far the mouse turns the
 * view, the hand in first person, a forced smooth camera, the wheel while playing, and the visible
 * chunks when the field of view widens. Client view only: what the mouse does is what a lower
 * sensitivity option would do, and nothing here reaches the server or the game's logic.
 */
final class GameHooksCamera {

    /** Multiplies each frame's mouse turn (1 = the player's sensitivity). */
    private static float lookScale = 1.0F;

    /** The held item and the arm in first person are not drawn. */
    private static boolean handHidden;

    /** The smooth camera is forced on, and what the player's choice was before. */
    private static boolean smoothForced;

    private static boolean smoothBefore;

    /** The world's field of view of the last request, to see it widen. */
    private static float lastWorldFov;

    /** What the wheel does to the hotbar while playing: one of the WHEEL_ constants. */
    private static int wheelMode = GameHooks.WHEEL_NORMAL;

    private GameHooksCamera() {}

    static void setLookScale(float scale) {
        lookScale = scale > 0.0F && scale <= 1.0e3F ? scale : 1.0F;
    }

    static void setWheelMode(int mode) {
        wheelMode =
                mode == GameHooks.WHEEL_INVERTED || mode == GameHooks.WHEEL_OFF
                        ? mode
                        : GameHooks.WHEEL_NORMAL;
    }

    static void setHandHidden(boolean hidden) {
        handHidden = hidden;
    }

    /**
     * Forces the game's smooth camera (F8) on, or gives the player's choice back. When it was off
     * before, the filters are zeroed on the way back, so the next time starts with no leftover
     * movement; a player's own smooth camera keeps its motion.
     */
    static void setSmoothCamera(boolean on) {
        if (on == smoothForced) {
            return;
        }
        try {
            GameSettings s = Minecraft.getMinecraft().gameSettings;
            if (on) {
                smoothBefore = s.smoothCamera;
                s.smoothCamera = true;
            } else {
                s.smoothCamera = smoothBefore;
                if (!smoothBefore) {
                    GameHooksRender.resetCameraSmoothing();
                }
            }
            smoothForced = on;
        } catch (Throwable e) {
            GameHooks.fail("setSmoothCamera", e);
        }
    }

    /**
     * In place of EntityPlayerSP.setAngles inside EntityRenderer.updateCameraAndRender (both calls,
     * with and without the smooth camera): the frame's mouse turn, scaled.
     */
    static void look(Object player, float yaw, float pitch) {
        float s = lookScale;
        float y = yaw * s;
        float p = pitch * s;
        if (HookWanted.mouseLook && GameHooks.SINK != null) {
            LookTurn t = TURN;
            t.yaw = y;
            t.pitch = p;
            t.cancelled = false;
            try {
                GameHooks.SINK.mouseLook(t);
                if (t.cancelled) {
                    return;
                }
                y = t.yaw;
                p = t.pitch;
            } catch (Throwable e) {
                GameHooks.fail("mouseLook", e);
            }
        }
        ((EntityPlayerSP) player).setAngles(y, p);
    }

    private static final LookTurn TURN = new LookTurn();

    private static final CameraAngles ANGLES = new CameraAngles();

    /**
     * In place of orientCamera in EntityRenderer.setupCameraTransform: the listener's angles are
     * applied as extra turns of the view around the game's own (roll and pitch before, yaw after;
     * the eye-height step that ends orientCamera is along the vertical axis, so the yaw turn after
     * it is the same as one before it).
     */
    static void orientCamera(Object renderer, float partialTicks) {
        EntityRenderer r = (EntityRenderer) renderer;
        turnYaw = 0.0F;
        turnPitch = 0.0F;
        if (!HookWanted.cameraSetup || GameHooks.SINK == null) {
            r.orientCamera(partialTicks);
            return;
        }
        Entity view = Minecraft.getMinecraft().getRenderViewEntity();
        CameraAngles a = ANGLES;
        float yaw = 0.0F;
        float pitch = 0.0F;
        if (view != null) {
            yaw = view.prevRotationYaw + (view.rotationYaw - view.prevRotationYaw) * partialTicks;
            pitch =
                    view.prevRotationPitch
                            + (view.rotationPitch - view.prevRotationPitch) * partialTicks;
        }
        a.yaw = yaw;
        a.pitch = pitch;
        a.roll = 0.0F;
        a.partialTicks = partialTicks;
        try {
            GameHooks.SINK.cameraSetup(a);
        } catch (Throwable e) {
            GameHooks.fail("cameraSetup", e);
            a.yaw = yaw;
            a.pitch = pitch;
            a.roll = 0.0F;
        }
        turnYaw = a.yaw - yaw;
        turnPitch = a.pitch - pitch;
        if (a.roll != 0.0F) {
            GLMatrix.rotate(a.roll, 0.0F, 0.0F, 1.0F);
        }
        if (a.pitch != pitch) {
            GLMatrix.rotate(a.pitch - pitch, 1.0F, 0.0F, 0.0F);
        }
        r.orientCamera(partialTicks);
        if (a.yaw != yaw) {
            GLMatrix.rotate(a.yaw - yaw, 0.0F, 1.0F, 0.0F);
        }
    }

    /** The view's extra turn of this frame's CameraSetup (degrees; 0 without a listener). */
    private static float turnYaw;

    private static float turnPitch;

    /** The front view's value of GameSettings.thirdPersonView. */
    private static final int FRONT_VIEW = 2;

    private static final float RADIANS = (float) (Math.PI / 180.0);

    /**
     * After ActiveRenderInfo.updateRenderInfo in EntityRenderer.renderWorldPass: the camera-facing
     * axes the particles are drawn with follow a view turned by CameraSetup (the game computes them
     * from the player's own angles, the same way, with the turn added).
     */
    static void renderInfoUpdated() {
        if (turnYaw == 0.0F && turnPitch == 0.0F) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        EntityPlayer p = mc.thePlayer;
        if (p == null) {
            return;
        }
        // In the front view the game flips the axes, and that camera's pitch is the opposite one.
        float sign = mc.gameSettings.thirdPersonView == FRONT_VIEW ? -1.0F : 1.0F;
        float pitch = (p.rotationPitch + sign * turnPitch) * RADIANS;
        float yaw = (p.rotationYaw + turnYaw) * RADIANS;
        float x = MathHelper.cos(yaw) * sign;
        float z = MathHelper.sin(yaw) * sign;
        ActiveRenderInfo.rotationX = x;
        ActiveRenderInfo.rotationZ = z;
        ActiveRenderInfo.rotationYZ = -z * MathHelper.sin(pitch) * sign;
        ActiveRenderInfo.rotationXY = x * MathHelper.sin(pitch) * sign;
        ActiveRenderInfo.rotationXZ = MathHelper.cos(pitch);
    }

    /**
     * After RenderManager.cacheActiveRenderInfo (engine.TagPitch): the angles name labels and
     * sprites face the camera with follow the turned view too.
     */
    static void renderViewCached(Object manager) {
        if (turnYaw == 0.0F && turnPitch == 0.0F) {
            return;
        }
        RenderManager rm = (RenderManager) manager;
        rm.playerViewY += turnYaw;
        rm.playerViewX += turnPitch;
    }

    /** In place of hurtCameraEffect in setupCameraTransform and renderHand. */
    static void hurtCamera(Object renderer, float partialTicks) {
        if (HookWanted.hurtCamera && GameHooks.SINK != null) {
            try {
                // the shake's roll comes through Visuals.hurtRotate, which asks hurtRoll
                hurtAsk = true;
                ((EntityRenderer) renderer).hurtCameraEffect(partialTicks);
            } finally {
                hurtAsk = false;
            }
            return;
        }
        ((EntityRenderer) renderer).hurtCameraEffect(partialTicks);
    }

    private static boolean hurtAsk;

    /** The roll of the hurt shake (Visuals.hurtRotate, the rotation around the view axis). */
    public static float hurtRoll(float angle) {
        if (!hurtAsk) {
            return angle;
        }
        try {
            return GameHooks.SINK.hurtCamera(angle);
        } catch (Throwable e) {
            GameHooks.fail("hurtCamera", e);
            return angle;
        }
    }

    /** In place of setupViewBobbing in setupCameraTransform and renderHand. */
    static void viewBobbing(Object renderer, float partialTicks) {
        if (HookWanted.viewBobbing && GameHooks.SINK != null) {
            try {
                if (GameHooks.SINK.viewBobbing()) {
                    return;
                }
            } catch (Throwable e) {
                GameHooks.fail("viewBobbing", e);
            }
        }
        ((EntityRenderer) renderer).setupViewBobbing(partialTicks);
    }

    /**
     * In place of ItemRenderer.renderItemInFirstPerson inside EntityRenderer.renderHand: the held
     * item and the arm. The overlays drawn after it (fire, water, inside a block) stay.
     */
    static void firstPersonHand(Object itemRenderer, float partialTicks) {
        if (handHidden) {
            return;
        }
        if (HookWanted.handDraw && GameHooks.SINK != null) {
            try {
                if (GameHooks.SINK.handDraw(partialTicks)) {
                    return;
                }
            } catch (Throwable e) {
                GameHooks.fail("handDraw", e);
            }
        }
        ((ItemRenderer) itemRenderer).renderItemInFirstPerson(partialTicks);
    }

    /**
     * In place of Mouse.getEventDWheel in Minecraft.runTick: a wheel a listener takes (a zoom
     * level) reaches the game as no wheel — the hotbar slot and the spectator's flying speed stay.
     * The listener sees it first, so a zoom level still follows the wheel when the player turned it
     * off for the hotbar. Screens read the wheel on their own path and are not touched: chat, lists
     * and the creative inventory keep scrolling.
     */
    static int eventWheel() {
        int wheel = Mouse.getEventDWheel();
        if (wheel == 0) {
            return 0;
        }
        if (GameHooks.SINK != null) {
            try {
                if (GameHooks.SINK.mouseWheel(wheel)) {
                    return 0;
                }
            } catch (Throwable e) {
                GameHooks.fail("mouseWheel", e);
            }
        }
        if (wheelMode == GameHooks.WHEEL_OFF) {
            return 0;
        }
        return wheelMode == GameHooks.WHEEL_INVERTED ? -wheel : wheel;
    }

    /**
     * After each world field of view: when it widens (a zoom going out), the terrain redoes the
     * visible-chunk search. Standing still, the game keeps the chunks found with the narrow view,
     * and the screen edges would lack the ones outside it until the camera moved.
     */
    static void worldFov(float fov) {
        if (fov > lastWorldFov + 1.0e-3F) {
            RenderGlobal rg = Minecraft.getMinecraft().renderGlobal;
            if (rg != null) {
                rg.setDisplayListEntitiesDirty();
            }
        }
        lastWorldFov = fov;
    }
}
