// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.engine;

import net.minecraft.core.BlockPos;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * What one change did, so undo can revert it.
 * @param restoreTo what undo puts back: the old block, or air when the old block was broken and its
 *                  drops were handed out (bringing it back too would duplicate items)
 * @param item      handed back on undo (the block we placed), or null if we placed nothing
 */
public record UndoEntry(BlockPos pos, BlockState restoreTo, BlockState after, @Nullable Item item) {}
