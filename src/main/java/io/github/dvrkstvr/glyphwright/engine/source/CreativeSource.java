// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.engine.source;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** Infinite source for the Creative Codex: blocks are created from nothing. */
public final class CreativeSource implements BlockSource {
    public static final CreativeSource INSTANCE = new CreativeSource();

    private CreativeSource() {}

    @Override
    public int count(ServerPlayer player, Item item) {
        return Integer.MAX_VALUE;
    }

    @Override
    public int extract(ServerPlayer player, Item item, int amount) {
        return amount;
    }

    @Override
    public void giveBack(ServerPlayer player, ItemStack stack) {
        // Nothing to return: the blocks never existed.
    }
}
