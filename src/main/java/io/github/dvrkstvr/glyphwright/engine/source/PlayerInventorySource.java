// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.engine.source;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * Pulls blocks from the player's own inventory. Only "plain" stacks count: anything carrying
 * extra components (shulker boxes with contents, named or NBT-carrying blocks) is skipped so a
 * build can never eat or duplicate data-bearing items.
 */
public final class PlayerInventorySource implements BlockSource {
    public static final PlayerInventorySource INSTANCE = new PlayerInventorySource();

    private PlayerInventorySource() {}

    private static boolean usable(ItemStack stack, Item item) {
        return !stack.isEmpty() && stack.is(item) && stack.getComponentsPatch().isEmpty();
    }

    @Override
    public int count(ServerPlayer player, Item item) {
        return countUsable(player, item);
    }

    /** Side-neutral count, so the client preview can show exactly what the server will accept. */
    public static int countUsable(Player player, Item item) {
        Inventory inv = player.getInventory();
        int total = 0;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack stack = inv.getItem(i);
            if (usable(stack, item)) total += stack.getCount();
        }
        return total;
    }

    @Override
    public int extract(ServerPlayer player, Item item, int amount) {
        Inventory inv = player.getInventory();
        int removed = 0;
        for (int i = 0; i < inv.getContainerSize() && removed < amount; i++) {
            ItemStack stack = inv.getItem(i);
            if (!usable(stack, item)) continue;
            int take = Math.min(amount - removed, stack.getCount());
            stack.shrink(take);
            removed += take;
        }
        if (removed > 0) inv.setChanged();
        return removed;
    }

    @Override
    public void giveBack(ServerPlayer player, ItemStack stack) {
        if (!player.getInventory().add(stack)) {
            player.drop(stack, false);
        }
    }
}
