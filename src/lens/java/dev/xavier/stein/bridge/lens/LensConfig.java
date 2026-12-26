/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.bridge.lens;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import dev.xavier.stein.bridge.core.Log;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;

/**
 * config/steinlens.json. Read and written field by field (no reflection): the distribution jar has
 * its names shrunk and renamed, and the field names here do not survive.
 */
final class LensConfig {

    boolean dynamicFov = false;

    /** Raw mouse motion while looking around (core Input.setRawMouse). */
    boolean rawMouse = true;

    boolean zoom = true;
    boolean zoomSmoothCamera = true;

    /** Field-of-view divisor when zooming (the zoom level). */
    float zoomFactor = 4.0F;

    /** Zoom levels the file and the options accept. */
    static final float ZOOM_MIN = 1.1F;

    static final float ZOOM_MAX = 50.0F;

    /** The longest zoom transition, in milliseconds. */
    static final int ZOOM_TIME_MAX = 3000;

    /** The zoom key switches the zoom on and off instead of zooming while held. */
    boolean zoomToggle = false;

    /** Time to zoom all the way in, and back out, in milliseconds; 0 = at once (as before). */
    int zoomInMs = 0;

    int zoomOutMs = 0;

    /** The transition's curve, one of ZoomState's. */
    int zoomCurve = ZoomState.EASE_OUT;

    /** The wheel changes the level while zoomed, and the hotbar slot stays. */
    boolean zoomScroll = false;

    /** Each wheel notch multiplies (or divides) the level by this. */
    float zoomScrollStep = 1.25F;

    /** The wheel stops at these levels. */
    float zoomScrollMin = 1.5F;

    float zoomScrollMax = 50.0F;

    /** The level eases to the wheel's (otherwise it jumps). */
    boolean zoomScrollSmooth = true;

    /** The level the wheel chose stays for the next zoom (otherwise each starts at its own). */
    boolean zoomScrollRemember = false;

    /** The level appears above the hotbar when the wheel changes it. */
    boolean zoomShowLevel = false;

    /** The second zoom key's level (that key starts unbound). */
    float zoomSecondaryFactor = 10.0F;

    /** The mouse turns the view less the closer the zoom (the same feel as without it). */
    boolean zoomScaleSensitivity = false;

    /** The held item and the arm are not drawn while zoomed. */
    boolean zoomHideHand = false;

    /** Per-enchantment item textures from resource packs. */
    boolean customItems = true;

    /** The resource packs' own sky (sky.CustomSky). */
    boolean customSky = true;

    /** Connected blocks (connected textures from resource packs). */
    boolean connectedTextures = true;

    /** Enchantment glint: 0 on, 1 near only, 2 off (the Visuals.GLINT_*). */
    int glint = 0;

    /** Up to how many blocks from the camera "near only" keeps the glint. */
    float glintNearBlocks = 16.0F;

    /** Maximum nametag distance, in blocks; 0 = the game's (64). */
    int nametagDistance = 0;

    /** Worn armor in view. */
    boolean armor = true;

    /** The camera's roll on taking damage, in percent of the game's (Visuals.setHurtShake). */
    int hurtShake = 100;

    /**
     * The colors a player or mob can flash when hit, RGB: the game's red first, then the ones the
     * damage color option offers (steinlens.damageColor.N).
     */
    static final int[] DAMAGE_COLORS = {
        0xFF0000, 0xA00000, 0xFF4F9A, 0xFF8000, 0x9A3CFF, 0x2F6BFF, 0xFFFFFF
    };

    /** The damage flash's color, an index into {@link #DAMAGE_COLORS} (0 = the game's red). */
    int damageColor = 0;

    /** The damage flash's strength, in percent of the game's (SteinOverDamage.configure). */
    int damageStrength = 100;

    /** Bloom: 0 off, 1 low, 2 high (the SteinPostFx.BLOOM_*). */
    int bloom = 0;

    /** Smoothing of object outlines (where the depth breaks; textures stay sharp). */
    boolean smoothEdges = false;

    /** Anisotropic filtering: 1 (off), 2, 4, 8 or 16 (SteinTextureFilter). */
    int anisotropy = 1;

    /** The terrain's pixels sampled four times (SteinTextureFilter). */
    boolean supersample = false;

    /** Sharpening, 0 (off) to 3 (SteinPostFx). */
    int sharpen = 0;

    /** Motion blur: 0 off, 1 the camera's motion, 2 the trail (SteinMotionBlur). */
    int motionBlur = 0;

    /** The motion blur's strength, 1 to 10. */
    int motionBlurStrength = 4;

    /** The hand trails with the rest of the image (Trail only; SteinMotionBlur). */
    boolean motionBlurHand = false;

    /** The wheel on the hotbar: 0 normal, 1 inverted, 2 off (GameHooks.WHEEL_*; Controls). */
    int scrollWheel = 0;

    /** The enchanted-hit particles on every hit, enchanted weapon or not (engine/HitParticles). */
    boolean alwaysSharpness = false;

    /**
     * The world's resolution, in percent of the window's (SteinRenderScale); 0 is automatic: the
     * window's own, as the game does.
     */
    int renderScale = 0;

    /** HDR output (Vulkan with an HDR screen): lights brighter than the white of the menus. */
    boolean hdr = false;

    /** The HDR calibration's defaults: the white, the peak (nits) and the shadows (0 to 100). */
    static final int HDR_WHITE = 200;

    static final int HDR_PEAK = 1000;
    static final int HDR_BLACK = 50;

    /** HDR calibration: the white of the menus and the world, in nits. */
    int hdrWhite = HDR_WHITE;

    /** HDR calibration: the screen's peak brightness, in nits. */
    int hdrPeak = HDR_PEAK;

    /**
     * HDR calibration: the shadows, 0 to 100; 50 leaves them as drawn, less deepens them, more
     * lifts them (SteinHdr).
     */
    int hdrBlack = HDR_BLACK;

    /** HDR in Stein's look (soft, vivid, moody) or as drawn (SteinHdr). */
    boolean hdrLook = true;

    /**
     * HDR's quick quality (the frame in 8 bits, the lights in a 16-bit layer) or the maximum (the
     * whole frame in 16 bits), SteinHdr.
     */
    boolean hdrQuick = true;

    /** Sine and cosine from a compact table (Visuals.setCompactAngles). */
    boolean compactAngles = false;

    /** Fog: 0 normal, 1 light, 2 off (the Visuals.FOG_*). */
    int fog = 0;

    /** Blocks above the game's cloud height. */
    int cloudHeight = 0;

    /**
     * Drawing straight to the window, without the intermediate framebuffer
     * (Visuals.setDirectRendering).
     */
    boolean directRender = false;

    /** Finished chunks uploaded per frame; 0 = like the game. */
    int chunkUploads = 0;

    /** A chunk is only built with all 8 neighbors loaded. */
    boolean waitNeighbors = true;

    /** Extended distance: 0 off, 1 memory, 2 disk (the Visuals.KEEP_*). */
    int keepChunks = 0;

    /** Limit of the stored terrain, in MB (memory and disk). */
    int keepChunksMb = 512;

    /**
     * The game's rain and snow in view; when off, there is no drop, splash, sound or sky darkened
     * by rain.
     */
    boolean rain = true;

    /** VSync, when on, is the fast one where the window has it (Display.setFastVSync). */
    boolean fastVsync = false;

    // What a weak computer can leave out (LowDetail): distances in blocks, 0 = as the game draws.

    /** Farthest entities drawn (players, bosses and shots always are). */
    int entityDistance = 0;

    /** Farthest chests, signs, heads and the like drawn. */
    int tileDistance = 0;

    /** Past this, players are drawn without armor, held item and cape. */
    int simplePlayers = 0;

    /** Water, lava, fire and the like move. */
    boolean animatedTextures = true;

    /** Chunks fade in from the fog the first time they appear (SteinChunkFade). */
    boolean chunkFade = true;

    /** 1.7 animations (OldAnimations): the master switch and each part. */
    boolean oldAnimations = true;

    boolean oldBlockHit = true;
    boolean oldItems = true;
    boolean oldSwordBlock = true;
    boolean oldBow = true;
    boolean oldRod = true;
    boolean oldBlockPose = true;
    boolean oldArmorHurt = true;

    void load(File file) {
        if (!file.isFile()) {
            save(file);
        } else {
            read(file);
        }
        overrides();
    }

    private void read(File file) {
        try (Reader r = new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8)) {
            JsonObject o = new JsonParser().parse(r).getAsJsonObject();
            dynamicFov = bool(o, "dynamicFov", dynamicFov);
            rawMouse = bool(o, "rawMouse", rawMouse);
            zoom = bool(o, "zoom", zoom);
            zoomSmoothCamera = bool(o, "zoomSmoothCamera", zoomSmoothCamera);
            zoomFactor = level(o, "zoomFactor", zoomFactor);
            zoomToggle = bool(o, "zoomToggle", zoomToggle);
            zoomInMs = integer(o, "zoomInMs", zoomInMs, 0, ZOOM_TIME_MAX);
            zoomOutMs = integer(o, "zoomOutMs", zoomOutMs, 0, ZOOM_TIME_MAX);
            zoomCurve = integer(o, "zoomCurve", zoomCurve, 0, ZoomState.CURVES - 1);
            zoomScroll = bool(o, "zoomScroll", zoomScroll);
            if (o.has("zoomScrollStep")) {
                zoomScrollStep =
                        Math.max(1.01F, Math.min(3.0F, o.get("zoomScrollStep").getAsFloat()));
            }
            zoomScrollMin = level(o, "zoomScrollMin", zoomScrollMin);
            zoomScrollMax = level(o, "zoomScrollMax", zoomScrollMax);
            if (zoomScrollMax < zoomScrollMin) {
                float t = zoomScrollMin;
                zoomScrollMin = zoomScrollMax;
                zoomScrollMax = t;
            }
            zoomScrollSmooth = bool(o, "zoomScrollSmooth", zoomScrollSmooth);
            zoomScrollRemember = bool(o, "zoomScrollRemember", zoomScrollRemember);
            zoomShowLevel = bool(o, "zoomShowLevel", zoomShowLevel);
            zoomSecondaryFactor = level(o, "zoomSecondaryFactor", zoomSecondaryFactor);
            zoomScaleSensitivity = bool(o, "zoomScaleSensitivity", zoomScaleSensitivity);
            zoomHideHand = bool(o, "zoomHideHand", zoomHideHand);
            customItems = bool(o, "customItems", customItems);
            customSky = bool(o, "customSky", customSky);
            connectedTextures = bool(o, "connectedTextures", connectedTextures);
            glint = integer(o, "glint", glint, 0, 2);
            if (o.has("glintNearBlocks")) {
                glintNearBlocks =
                        Math.max(2.0F, Math.min(64.0F, o.get("glintNearBlocks").getAsFloat()));
            }
            nametagDistance = integer(o, "nametagDistance", nametagDistance, 0, 64);
            armor = bool(o, "armor", armor);
            hurtShake = integer(o, "hurtShake", hurtShake, 0, 100);
            damageColor = integer(o, "damageColor", damageColor, 0, DAMAGE_COLORS.length - 1);
            damageStrength = integer(o, "damageStrength", damageStrength, 0, 100);
            bloom = integer(o, "bloom", bloom, 0, 2);
            smoothEdges = bool(o, "smoothEdges", smoothEdges);
            anisotropy = integer(o, "anisotropy", anisotropy, 1, 16);
            supersample = bool(o, "supersample", supersample);
            sharpen = integer(o, "sharpen", sharpen, 0, 3);
            motionBlur = integer(o, "motionBlur", motionBlur, 0, 2);
            motionBlurStrength = integer(o, "motionBlurStrength", motionBlurStrength, 1, 10);
            motionBlurHand = bool(o, "motionBlurHand", motionBlurHand);
            scrollWheel = integer(o, "scrollWheel", scrollWheel, 0, 2);
            alwaysSharpness = bool(o, "alwaysSharpness", alwaysSharpness);
            renderScale = integer(o, "renderScale", renderScale, 0, 200);
            if (renderScale != 0 && renderScale < 30) {
                renderScale = 30;
            }
            hdr = bool(o, "hdr", hdr);
            hdrWhite = integer(o, "hdrWhite", hdrWhite, 80, 1000);
            hdrPeak = integer(o, "hdrPeak", hdrPeak, 200, 10000);
            hdrBlack = integer(o, "hdrBlack", hdrBlack, 0, 100);
            hdrLook = bool(o, "hdrLook", hdrLook);
            hdrQuick = bool(o, "hdrQuick", hdrQuick);
            compactAngles = bool(o, "compactAngles", compactAngles);
            fog = integer(o, "fog", fog, 0, 2);
            cloudHeight = integer(o, "cloudHeight", cloudHeight, 0, 256);
            directRender = bool(o, "directRender", directRender);
            chunkUploads = integer(o, "chunkUploads", chunkUploads, 0, 64);
            waitNeighbors = bool(o, "waitNeighbors", waitNeighbors);
            keepChunks = integer(o, "keepChunks", keepChunks, 0, 2);
            keepChunksMb = integer(o, "keepChunksMB", keepChunksMb, 64, 8192);
            rain = bool(o, "rain", rain);
            chunkFade = bool(o, "chunkFade", chunkFade);
            fastVsync = bool(o, "fastVsync", fastVsync);
            entityDistance = integer(o, "entityDistance", entityDistance, 0, 256);
            tileDistance = integer(o, "tileDistance", tileDistance, 0, 256);
            simplePlayers = integer(o, "simplePlayers", simplePlayers, 0, 256);
            animatedTextures = bool(o, "animatedTextures", animatedTextures);
            oldAnimations = bool(o, "oldAnimations", oldAnimations);
            oldBlockHit = bool(o, "oldBlockHit", oldBlockHit);
            oldItems = bool(o, "oldItems", oldItems);
            oldSwordBlock = bool(o, "oldSwordBlock", oldSwordBlock);
            oldBow = bool(o, "oldBow", oldBow);
            oldRod = bool(o, "oldRod", oldRod);
            oldBlockPose = bool(o, "oldBlockPose", oldBlockPose);
            oldArmorHurt = bool(o, "oldArmorHurt", oldArmorHurt);
        } catch (Exception e) {
            Log.info("lens", file + " unreadable, using defaults: " + e);
        }
    }

    /** Measurement properties, with or without a file. */
    private void overrides() {
        // Measurement A/B: -Dsteinlens.customItems=true|false
        // and -Dsteinlens.connectedTextures=true|false override
        // the file, without saving to it.
        String cit = LensOptions.CUSTOM_ITEMS;
        if (cit != null) {
            customItems = Boolean.parseBoolean(cit);
        }
        String ctm = LensOptions.CONNECTED_TEXTURES;
        if (ctm != null) {
            connectedTextures = Boolean.parseBoolean(ctm);
        }
    }

    void save(File file) {
        JsonObject o = new JsonObject();
        o.addProperty("dynamicFov", dynamicFov);
        o.addProperty("rawMouse", rawMouse);
        o.addProperty("zoom", zoom);
        o.addProperty("zoomSmoothCamera", zoomSmoothCamera);
        o.addProperty("zoomFactor", zoomFactor);
        o.addProperty("zoomToggle", zoomToggle);
        o.addProperty("zoomInMs", zoomInMs);
        o.addProperty("zoomOutMs", zoomOutMs);
        o.addProperty("zoomCurve", zoomCurve);
        o.addProperty("zoomScroll", zoomScroll);
        o.addProperty("zoomScrollStep", zoomScrollStep);
        o.addProperty("zoomScrollMin", zoomScrollMin);
        o.addProperty("zoomScrollMax", zoomScrollMax);
        o.addProperty("zoomScrollSmooth", zoomScrollSmooth);
        o.addProperty("zoomScrollRemember", zoomScrollRemember);
        o.addProperty("zoomShowLevel", zoomShowLevel);
        o.addProperty("zoomSecondaryFactor", zoomSecondaryFactor);
        o.addProperty("zoomScaleSensitivity", zoomScaleSensitivity);
        o.addProperty("zoomHideHand", zoomHideHand);
        o.addProperty("customItems", customItems);
        o.addProperty("customSky", customSky);
        o.addProperty("connectedTextures", connectedTextures);
        o.addProperty("glint", glint);
        o.addProperty("glintNearBlocks", glintNearBlocks);
        o.addProperty("nametagDistance", nametagDistance);
        o.addProperty("armor", armor);
        o.addProperty("hurtShake", hurtShake);
        o.addProperty("damageColor", damageColor);
        o.addProperty("damageStrength", damageStrength);
        o.addProperty("bloom", bloom);
        o.addProperty("smoothEdges", smoothEdges);
        o.addProperty("anisotropy", anisotropy);
        o.addProperty("supersample", supersample);
        o.addProperty("sharpen", sharpen);
        o.addProperty("motionBlur", motionBlur);
        o.addProperty("motionBlurStrength", motionBlurStrength);
        o.addProperty("motionBlurHand", motionBlurHand);
        o.addProperty("scrollWheel", scrollWheel);
        o.addProperty("alwaysSharpness", alwaysSharpness);
        o.addProperty("renderScale", renderScale);
        o.addProperty("hdr", hdr);
        o.addProperty("hdrWhite", hdrWhite);
        o.addProperty("hdrPeak", hdrPeak);
        o.addProperty("hdrBlack", hdrBlack);
        o.addProperty("hdrLook", hdrLook);
        o.addProperty("hdrQuick", hdrQuick);
        o.addProperty("compactAngles", compactAngles);
        o.addProperty("fog", fog);
        o.addProperty("cloudHeight", cloudHeight);
        o.addProperty("directRender", directRender);
        o.addProperty("chunkUploads", chunkUploads);
        o.addProperty("waitNeighbors", waitNeighbors);
        o.addProperty("keepChunks", keepChunks);
        o.addProperty("keepChunksMB", keepChunksMb);
        o.addProperty("rain", rain);
        o.addProperty("chunkFade", chunkFade);
        o.addProperty("fastVsync", fastVsync);
        o.addProperty("entityDistance", entityDistance);
        o.addProperty("tileDistance", tileDistance);
        o.addProperty("simplePlayers", simplePlayers);
        o.addProperty("animatedTextures", animatedTextures);
        o.addProperty("oldAnimations", oldAnimations);
        o.addProperty("oldBlockHit", oldBlockHit);
        o.addProperty("oldItems", oldItems);
        o.addProperty("oldSwordBlock", oldSwordBlock);
        o.addProperty("oldBow", oldBow);
        o.addProperty("oldRod", oldRod);
        o.addProperty("oldBlockPose", oldBlockPose);
        o.addProperty("oldArmorHurt", oldArmorHurt);
        file.getAbsoluteFile().getParentFile().mkdirs();
        try (Writer w =
                new OutputStreamWriter(new FileOutputStream(file), StandardCharsets.UTF_8)) {
            new GsonBuilder().setPrettyPrinting().create().toJson(o, w);
        } catch (IOException e) {
            Log.info("lens", "could not write " + file + ": " + e);
        }
    }

    private static boolean bool(JsonObject o, String key, boolean fallback) {
        return o.has(key) ? o.get(key).getAsBoolean() : fallback;
    }

    /** A zoom level, brought into range; NaN keeps the fallback. */
    private static float level(JsonObject o, String key, float fallback) {
        if (!o.has(key)) {
            return fallback;
        }
        float v = o.get(key).getAsFloat();
        return Float.isNaN(v) ? fallback : Math.max(ZOOM_MIN, Math.min(ZOOM_MAX, v));
    }

    private static int integer(JsonObject o, String key, int fallback, int min, int max) {
        return o.has(key) ? Math.max(min, Math.min(max, o.get(key).getAsInt())) : fallback;
    }
}
