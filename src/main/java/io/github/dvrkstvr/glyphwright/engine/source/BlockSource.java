// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.engine.source;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * Where the blocks for a build come from. Survival tiers always pull real items;
 * later an AE2 / Refined Storage link module plugs in here as another source.
 */
public interface BlockSource {
    /** How many of {@code item} are available right now. */
    int count(ServerPlayer player, Item item);

    /** Remove up to {@code amount} of {@code item}. Returns how many were actually removed. */
    int extract(ServerPlayer player, Item item, int amount);

    /** Return items (from undo or a failed placement) to wherever they came from. */
    void giveBack(ServerPlayer player, ItemStack stack);
}
