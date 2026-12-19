// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.blueprint;

import io.github.dvrkstvr.glyphwright.engine.Clipboard;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * A player's project in one dimension: ghost blocks placed in Design mode, waiting to be built.
 * Ghosts have no collision and exist only here (and in the owner's client copy), never in the world.
 */
public final class Blueprint {
    private final Map<BlockPos, BlockState> ghosts = new LinkedHashMap<>();

    public int size() {
        return ghosts.size();
    }

    public boolean isEmpty() {
        return ghosts.isEmpty();
    }

    public @Nullable BlockState get(BlockPos pos) {
        return ghosts.get(pos);
    }

    /** Set or clear (null) one ghost. @return what was there before */
    public @Nullable BlockState set(BlockPos pos, @Nullable BlockState state) {
        if (state == null || state.isAir()) return ghosts.remove(pos);
        return ghosts.put(pos.immutable(), state);
    }

    public void clear() {
        ghosts.clear();
    }

    public Map<BlockPos, BlockState> ghosts() {
        return Collections.unmodifiableMap(ghosts);
    }

    /** Everything this project still needs, for the material list. */
    public Map<Item, Integer> materials() {
        Map<Item, Integer> out = new HashMap<>();
        for (BlockState state : ghosts.values()) {
            out.merge(state.getBlock().asItem(), 1, Integer::sum);
        }
        return out;
    }

    /** Palette + packed positions, so a big blueprint saves compactly. */
    public CompoundTag save() {
        List<BlockState> palette = new ArrayList<>();
        Map<BlockState, Integer> index = new HashMap<>();
        long[] positions = new long[ghosts.size()];
        int[] ids = new int[ghosts.size()];
        int i = 0;
        for (Map.Entry<BlockPos, BlockState> e : ghosts.entrySet()) {
            positions[i] = e.getKey().asLong();
            ids[i] = index.computeIfAbsent(e.getValue(), s -> {
                palette.add(s);
                return palette.size() - 1;
            });
            i++;
        }
        ListTag paletteTag = new ListTag();
        for (BlockState state : palette) paletteTag.add(NbtUtils.writeBlockState(state));
        CompoundTag tag = new CompoundTag();
        tag.put("palette", paletteTag);
        tag.putLongArray("positions", positions);
        tag.putIntArray("states", ids);
        return tag;
    }

    public static Blueprint load(CompoundTag tag, HolderGetter<Block> blocks, int max) {
        Blueprint out = new Blueprint();
        ListTag paletteTag = tag.getList("palette", Tag.TAG_COMPOUND);
        List<BlockState> palette = new ArrayList<>(paletteTag.size());
        for (int i = 0; i < paletteTag.size(); i++) palette.add(NbtUtils.readBlockState(blocks, paletteTag.getCompound(i)));
        long[] positions = tag.getLongArray("positions");
        int[] ids = tag.getIntArray("states");
        int n = Math.min(Math.min(positions.length, ids.length), max);
        for (int i = 0; i < n; i++) {
            if (ids[i] < 0 || ids[i] >= palette.size()) continue;
            // Same cleanup as a copy, so an edited or old save can't hold ghosts worth more than they cost.
            BlockState clean = Clipboard.sanitize(palette.get(ids[i]));
            if (clean != null) out.set(BlockPos.of(positions[i]), clean);
        }
        return out;
    }
}
