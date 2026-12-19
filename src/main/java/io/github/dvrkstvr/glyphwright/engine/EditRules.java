// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.engine;

import net.minecraft.core.BlockPos;
import net.minecraft.world.item.Tier;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * How a tool may break blocks: which blocks it can harvest and where the drops go.
 * @param harvest the vanilla tool tier it mines like (stone, iron, netherite...)
 * @param drops   where drops from broken blocks end up
 */
public record EditRules(Tier harvest, Drops drops) {
    public enum Drops {
        /** Dropped in the world at the broken block (Dormant Glyph). */
        WORLD,
        /** Straight into the player's inventory, overflow at their feet (Kindled Glyph, Empowered Glyph). */
        INVENTORY,
        /** Deleted (Ascended Glyph, creative game mode). */
        NONE
    }

    /**
     * Whether a brush may break this block. Never: unbreakable blocks, block entities (chests,
     * machines: their contents would be lost), fluids, and blocks this tier couldn't harvest.
     * Same check on client (preview) and server (build).
     */
    public boolean canBreak(BlockGetter level, BlockPos pos, BlockState state) {
        if (state.isAir() || state.canBeReplaced()) return false;
        if (state.getDestroySpeed(level, pos) < 0) return false;
        if (state.hasBlockEntity()) return false;
        if (!state.getFluidState().isEmpty()) return false;
        // Two-part blocks (doors, beds, tall flowers) lose their drops when broken half by half.
        if (state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF) || state.hasProperty(BlockStateProperties.BED_PART)) {
            return false;
        }
        return !state.requiresCorrectToolForDrops() || !state.is(harvest.getIncorrectBlocksForDrops());
    }
}
