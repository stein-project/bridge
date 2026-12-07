/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Copyright (c) 2026 Breno Xavier
 */

package dev.xavier.stein.bridge.engine;

import java.util.Map;

/**
 * The TextureManager's lookup of a texture by its ResourceLocation, answered first by the same
 * ResourceLocation object seen before.
 *
 * <p>bindTexture and getTexture look the location up in a HashMap: the location's hash, a string
 * comparison per candidate and, with hundreds of player skins, tree bins. That is every entity part
 * and armor piece of every frame, 3 to 5% of the render thread with a crowd. The callers pass the
 * same ResourceLocation objects every frame (the renderers' constants, the skins, ArmorTextures),
 * so a small table keyed by the object's identity answers with what the map answered for it. Any
 * change to the map (loadTexture, deleteTexture, a reload) empties the table, and so does a change
 * of the map's size, for code that writes to the map directly; a miss asks the map as before.
 * {@code -Dsteinbridge.opt.vanillaTextureLookup=true} always asks the map.
 */
public final class TextureLookup {

    private static final boolean VANILLA = EngineOptions.VANILLA_TEXTURE_LOOKUP;

    // a power of two, well above the textures of a frame (hundreds of skins in a crowd)
    private static final int SIZE = 4096;

    /** One location and its texture: read as one reference, so another thread never mixes two. */
    private record Entry(Object location, Object texture) {}

    private static Entry[] table = new Entry[SIZE];

    /** The map the table answers for, and its size when the table was last emptied. */
    private static Object map;

    private static int size = -1;

    private TextureLookup() {}

    /**
     * In place of mapTextureObjects.get(location) in bindTexture and getTexture (render thread).
     */
    public static Object get(Object textures, Object location) {
        Map<?, ?> m = (Map<?, ?>) textures;
        if (VANILLA || location == null) {
            return m.get(location);
        }
        if (textures != map || m.size() != size) {
            clear(textures, m.size());
        }
        Entry[] t = table;
        int slot = System.identityHashCode(location) & (SIZE - 1);
        Entry e = t[slot];
        if (e != null && e.location == location) {
            return e.texture;
        }
        Object value = m.get(location);
        if (value != null) {
            t[slot] = new Entry(location, value);
        }
        return value;
    }

    /** In place of mapTextureObjects.put(location, texture) in loadTexture. */
    public static Object put(Object textures, Object location, Object texture) {
        @SuppressWarnings("unchecked")
        Map<Object, Object> m = (Map<Object, Object>) textures;
        Object old = m.put(location, texture);
        changed();
        return old;
    }

    /** The map changed (a texture added, replaced or deleted): the table is emptied. */
    public static void changed() {
        size = -1;
    }

    private static void clear(Object textures, int mapSize) {
        table = new Entry[SIZE];
        map = textures;
        size = mapSize;
    }
}
