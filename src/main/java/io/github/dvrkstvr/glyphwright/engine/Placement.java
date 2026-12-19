// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.engine;

import net.minecraft.core.BlockPos;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * One change the engine should make, and the item it costs.
 * @param state  the block to end up with (air for {@link Action#REMOVE})
 * @param item   the item consumed, or null for a removal
 */
public record Placement(BlockPos pos, BlockState state, @Nullable Item item, Action action) {
    public enum Action {
        /** Fill an empty (replaceable) spot. */
        PLACE,
        /** Break the block that's there (drops go out per tier), then place ours. */
        REPLACE,
        /** Break the block that's there; drops go out per tier. */
        REMOVE
    }

    public Placement(BlockPos pos, BlockState state, Item item) {
        this(pos, state, item, Action.PLACE);
    }
}
