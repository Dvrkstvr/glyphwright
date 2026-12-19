// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.blueprint;

import io.github.dvrkstvr.glyphwright.GlyphwrightConfig;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

/** Every player's blueprint for one dimension, saved with the world. */
public final class BlueprintStore extends SavedData {
    private static final String NAME = "glyphwright_blueprints";

    private final Map<UUID, Blueprint> blueprints = new HashMap<>();

    public static BlueprintStore get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(BlueprintStore::new, BlueprintStore::load, null), NAME);
    }

    /** The player's blueprint here, created empty on first use. */
    public Blueprint of(UUID player) {
        return blueprints.computeIfAbsent(player, id -> new Blueprint());
    }

    private static BlueprintStore load(CompoundTag tag, HolderLookup.Provider registries) {
        BlueprintStore store = new BlueprintStore();
        int max = GlyphwrightConfig.BLUEPRINT_MAX_GHOSTS.getDefault();
        try {
            max = GlyphwrightConfig.BLUEPRINT_MAX_GHOSTS.get();
        } catch (IllegalStateException notLoadedYet) {
            // Config not loaded yet: fall back to the default cap.
        }
        for (String key : tag.getAllKeys()) {
            UUID id;
            try {
                id = UUID.fromString(key);
            } catch (IllegalArgumentException e) {
                continue;
            }
            store.blueprints.put(id, Blueprint.load(tag.getCompound(key), registries.lookupOrThrow(Registries.BLOCK), max));
        }
        return store;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        for (Map.Entry<UUID, Blueprint> e : blueprints.entrySet()) {
            if (!e.getValue().isEmpty()) tag.put(e.getKey().toString(), e.getValue().save());
        }
        return tag;
    }
}
