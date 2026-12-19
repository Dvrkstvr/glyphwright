// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.engine.cost;

import io.github.dvrkstvr.glyphwright.GlyphwrightConfig;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/** Awakened Tablet: the runes now drink experience. */
public final class XpCost implements CostPolicy {
    public static final XpCost INSTANCE = new XpCost();

    private XpCost() {}

    @Override
    public @Nullable Component check(ServerPlayer player, ItemStack tool, int blocks) {
        long needed = (long) blocks * GlyphwrightConfig.AWAKENED_XP_PER_BLOCK.get();
        return totalXp(player) < needed
                ? Component.translatable("message.glyphwright.not_enough_xp", needed)
                : null;
    }

    @Override
    public boolean chargeOne(ServerPlayer player, ItemStack tool) {
        int cost = GlyphwrightConfig.AWAKENED_XP_PER_BLOCK.get();
        if (totalXp(player) < cost) return false;
        player.giveExperiencePoints(-cost);
        return true;
    }

    /** Total experience points the player holds, computed from level and progress (vanilla formula). */
    public static int totalXp(Player player) {
        int lvl = player.experienceLevel;
        int base;
        if (lvl <= 16) base = lvl * lvl + 6 * lvl;
        else if (lvl <= 31) base = (int) (2.5 * lvl * lvl - 40.5 * lvl + 360);
        else base = (int) (4.5 * lvl * lvl - 162.5 * lvl + 2220);
        return base + Math.round(player.experienceProgress * player.getXpNeededForNextLevel());
    }
}
