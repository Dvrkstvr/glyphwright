// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.engine.cost;

import io.github.dvrkstvr.glyphwright.GlyphwrightConfig;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/** Dormant Glyph: carving runes is tiring work. */
public final class HungerCost implements CostPolicy {
    public static final HungerCost INSTANCE = new HungerCost();
    /** Below this food level the glyph refuses to work, so it can't starve you. */
    private static final int MIN_FOOD = 3;

    private HungerCost() {}

    @Override
    public @Nullable Component check(ServerPlayer player, ItemStack tool, int blocks) {
        return player.getFoodData().getFoodLevel() < MIN_FOOD
                ? Component.translatable("message.glyphwright.too_hungry")
                : null;
    }

    @Override
    public boolean chargeOne(ServerPlayer player, ItemStack tool) {
        if (player.getFoodData().getFoodLevel() < MIN_FOOD) return false;
        player.causeFoodExhaustion(GlyphwrightConfig.DORMANT_EXHAUSTION_PER_BLOCK.get().floatValue());
        return true;
    }
}
