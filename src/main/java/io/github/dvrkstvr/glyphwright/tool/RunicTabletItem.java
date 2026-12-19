// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.tool;

import io.github.dvrkstvr.glyphwright.Glyphwright;
import io.github.dvrkstvr.glyphwright.registry.ModItems;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.level.Level;

/**
 * Tier 1. The only item that can take the Awakening enchantment (see
 * data/glyphwright/enchantment/awakening.json). Once enchanted it turns into an Awakened Tablet.
 */
public class RunicTabletItem extends GlyphToolItem {
    public static final ResourceKey<Enchantment> AWAKENING =
            ResourceKey.create(Registries.ENCHANTMENT, Glyphwright.id("awakening"));

    public RunicTabletItem(Properties properties) {
        super(ToolTier.RUNIC, properties);
    }

    @Override
    public boolean isEnchantable(ItemStack stack) {
        return true;
    }

    @Override
    public int getEnchantmentValue() {
        return 10;
    }

    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
        if (level.isClientSide() || !(entity instanceof Player player)) return;
        if (!isAwakened(stack)) return;
        // inventoryTick slot indices are per-compartment; only swap when we can see the exact stack.
        if (player.getInventory().getItem(slot) != stack) return;

        ItemStack awakened = new ItemStack(ModItems.AWAKENED_TABLET.get());
        awakened.applyComponents(stack.getComponentsPatch());
        awakened.remove(DataComponents.ENCHANTMENTS);
        player.getInventory().setItem(slot, awakened);
        level.playSound(null, player.blockPosition(), SoundEvents.ENCHANTMENT_TABLE_USE, SoundSource.PLAYERS, 1f, 0.6f);
        player.displayClientMessage(Component.translatable("message.glyphwright.awakened"), true);
    }

    private static boolean isAwakened(ItemStack stack) {
        ItemEnchantments enchantments = stack.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY);
        for (Holder<Enchantment> holder : enchantments.keySet()) {
            if (holder.is(AWAKENING)) return true;
        }
        return false;
    }
}
