// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.engine.cost;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * The extra price a tier charges on top of the blocks themselves: hunger, XP or FE.
 * Checked once for the whole action, then charged block by block as the engine places them.
 */
public interface CostPolicy {
    /** @return {@code null} if the player can afford {@code blocks} placements, else a reason. */
    @Nullable Component check(ServerPlayer player, ItemStack tool, int blocks);

    /** Charge for one placed block. @return false if the player ran out mid-build. */
    boolean chargeOne(ServerPlayer player, ItemStack tool);
}
