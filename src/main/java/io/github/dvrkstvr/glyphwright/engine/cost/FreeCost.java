// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.engine.cost;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

public final class FreeCost implements CostPolicy {
    public static final FreeCost INSTANCE = new FreeCost();

    private FreeCost() {}

    @Override
    public @Nullable Component check(ServerPlayer player, ItemStack tool, int blocks) {
        return null;
    }

    @Override
    public boolean chargeOne(ServerPlayer player, ItemStack tool) {
        return true;
    }
}
