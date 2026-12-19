// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.engine;

import net.minecraft.core.BlockPos;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.state.BlockState;

/** What a placement changed, so undo can restore it and hand the item back. */
public record UndoEntry(BlockPos pos, BlockState before, BlockState after, Item item) {}
