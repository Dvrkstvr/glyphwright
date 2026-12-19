// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.blueprint;

import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A player's "project": ghost blocks placed in Design mode, waiting to be built.
 * Not wired up yet. Planned flow (see docs/DESIGN.md):
 * <ol>
 *   <li>Design mode: fly freely, place any ghost block for free. Ghosts have no collision,
 *       real blocks stay solid.</li>
 *   <li>Blueprint board: drop schematics/templates in as more ghosts and arrange them.</li>
 *   <li>Build mode: right-click a ghost to fill it from your inventory (or a storage link).</li>
 * </ol>
 */
public final class Blueprint {
    private final String name;
    private final Map<BlockPos, BlockState> ghosts = new LinkedHashMap<>();

    public Blueprint(String name) {
        this.name = name;
    }

    public String name() {
        return name;
    }

    public void put(BlockPos pos, BlockState state) {
        if (state.isAir()) ghosts.remove(pos.immutable());
        else ghosts.put(pos.immutable(), state);
    }

    public void remove(BlockPos pos) {
        ghosts.remove(pos);
    }

    public Map<BlockPos, BlockState> ghosts() {
        return Collections.unmodifiableMap(ghosts);
    }

    /** Everything this project still needs, for the live material list. */
    public Map<Item, Integer> materials() {
        Map<Item, Integer> out = new HashMap<>();
        for (BlockState state : ghosts.values()) {
            out.merge(state.getBlock().asItem(), 1, Integer::sum);
        }
        return out;
    }
}
