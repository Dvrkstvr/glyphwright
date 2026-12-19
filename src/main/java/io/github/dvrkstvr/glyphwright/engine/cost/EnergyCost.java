// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.engine.cost;

import io.github.dvrkstvr.glyphwright.GlyphwrightConfig;
import io.github.dvrkstvr.glyphwright.registry.ModDataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/** Empowered Glyph: pure Forge Energy, stored on the tool itself. */
public final class EnergyCost implements CostPolicy {
    public static final EnergyCost INSTANCE = new EnergyCost();

    private EnergyCost() {}

    @Override
    public @Nullable Component check(ServerPlayer player, ItemStack tool, int blocks) {
        long needed = (long) blocks * GlyphwrightConfig.EMPOWERED_FE_PER_BLOCK.get();
        return stored(tool) < needed
                ? Component.translatable("message.glyphwright.not_enough_energy", needed)
                : null;
    }

    @Override
    public boolean chargeOne(ServerPlayer player, ItemStack tool) {
        int cost = GlyphwrightConfig.EMPOWERED_FE_PER_BLOCK.get();
        int stored = stored(tool);
        if (stored < cost) return false;
        tool.set(ModDataComponents.ENERGY.get(), stored - cost);
        return true;
    }

    public static int stored(ItemStack tool) {
        return tool.getOrDefault(ModDataComponents.ENERGY.get(), 0);
    }
}
