// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.blueprint;

import io.github.dvrkstvr.glyphwright.engine.Clipboard;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

/** Each player's saved templates (named copies) for the blueprint board. Kept with the world, not per dimension. */
public final class TemplateStore extends SavedData {
    public static final int MAX_TEMPLATES = 64;
    public static final int MAX_NAME = 32;
    private static final String NAME = "glyphwright_templates";

    public record Template(String name, Clipboard clipboard) {}

    private final Map<UUID, List<Template>> templates = new HashMap<>();

    public static TemplateStore get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(TemplateStore::new, TemplateStore::load, null), NAME);
    }

    public List<Template> of(UUID player) {
        return templates.computeIfAbsent(player, id -> new ArrayList<>());
    }

    private static TemplateStore load(CompoundTag tag, HolderLookup.Provider registries) {
        TemplateStore store = new TemplateStore();
        for (String key : tag.getAllKeys()) {
            UUID id;
            try {
                id = UUID.fromString(key);
            } catch (IllegalArgumentException e) {
                continue;
            }
            List<Template> list = new ArrayList<>();
            ListTag entries = tag.getList(key, Tag.TAG_COMPOUND);
            for (int i = 0; i < entries.size() && list.size() < MAX_TEMPLATES; i++) {
                CompoundTag entry = entries.getCompound(i);
                Clipboard.CODEC.parse(NbtOps.INSTANCE, entry.get("blocks")).result()
                        .ifPresent(clip -> list.add(new Template(clampName(entry.getString("name")), clip)));
            }
            store.templates.put(id, list);
        }
        return store;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        for (Map.Entry<UUID, List<Template>> e : templates.entrySet()) {
            if (e.getValue().isEmpty()) continue;
            ListTag list = new ListTag();
            for (Template t : e.getValue()) {
                Clipboard.CODEC.encodeStart(NbtOps.INSTANCE, t.clipboard()).result().ifPresent(blocks -> {
                    CompoundTag entry = new CompoundTag();
                    entry.putString("name", t.name());
                    entry.put("blocks", blocks);
                    list.add(entry);
                });
            }
            tag.put(e.getKey().toString(), list);
        }
        return tag;
    }

    public static String clampName(String name) {
        String clean = name.replaceAll("[\\p{Cntrl}§]", "").strip();
        if (clean.codePointCount(0, clean.length()) > MAX_NAME) {
            clean = clean.substring(0, clean.offsetByCodePoints(0, MAX_NAME)).strip();
        }
        return clean.isEmpty() ? "Template" : clean;
    }
}
