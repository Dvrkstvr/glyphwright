// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.engine;

import net.minecraft.core.BlockPos;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * What one change did, so undo can restore it.
 * @param item        handed back on undo (the block we placed), or null if we placed nothing
 * @param restoreItem paid on undo to put the old block back (it was broken and dropped), or null if free
 */
public record UndoEntry(BlockPos pos, BlockState before, BlockState after, @Nullable Item item,
                        @Nullable Item restoreItem) {
    public UndoEntry(BlockPos pos, BlockState before, BlockState after, Item item) {
        this(pos, before, after, item, null);
    }
}
