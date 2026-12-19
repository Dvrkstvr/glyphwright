// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.gametest;

import io.github.dvrkstvr.glyphwright.Glyphwright;
import io.github.dvrkstvr.glyphwright.registry.ModItems;
import io.github.dvrkstvr.glyphwright.tool.RunicTabletItem;
import java.util.List;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.tags.EnchantmentTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.EnchantmentInstance;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Checks the Runic Tablet → Awakened Tablet step without a person at the enchanting table:
 * the table offers Awakening, and an awakened tablet turns into the next tier.
 * Run with {@code ./gradlew runGameTestServer} (CI does this on every push).
 */
@GameTestHolder(Glyphwright.MOD_ID)
@PrefixGameTestTemplate(false)
public final class AwakeningTests {
    private AwakeningTests() {}

    private static Registry<Enchantment> enchantments(GameTestHelper helper) {
        return helper.getLevel().registryAccess().registryOrThrow(Registries.ENCHANTMENT);
    }

    /** The enchanting table rolls Awakening for a Runic Tablet at every table level from 1 to 30. */
    @GameTest(template = "empty")
    public static void enchantingTableOffersAwakening(GameTestHelper helper) {
        Registry<Enchantment> registry = enchantments(helper);
        Holder<Enchantment> awakening = registry.getHolderOrThrow(RunicTabletItem.AWAKENING);
        HolderSet.Named<Enchantment> table = registry.getTag(EnchantmentTags.IN_ENCHANTING_TABLE).orElseThrow();
        helper.assertTrue(table.contains(awakening), "Awakening is not in #minecraft:in_enchanting_table");

        ItemStack tablet = new ItemStack(ModItems.RUNIC_TABLET.get());
        helper.assertTrue(tablet.isEnchantable(), "Runic Tablet is not enchantable");
        helper.assertTrue(tablet.isPrimaryItemFor(awakening), "Runic Tablet is not a primary item for Awakening");

        RandomSource random = RandomSource.create(1234);
        for (int level = 1; level <= 30; level++) {
            for (int roll = 0; roll < 20; roll++) {
                List<EnchantmentInstance> offer = EnchantmentHelper.selectEnchantment(random, tablet, level, table.stream());
                boolean found = offer.stream().anyMatch(e -> e.enchantment.is(RunicTabletItem.AWAKENING));
                helper.assertTrue(found, "Table level " + level + " offered " + offer + " instead of Awakening");
            }
        }

        // Ordinary tools must never be offered Awakening.
        ItemStack pickaxe = new ItemStack(Items.IRON_PICKAXE);
        for (int roll = 0; roll < 50; roll++) {
            List<EnchantmentInstance> offer = EnchantmentHelper.selectEnchantment(random, pickaxe, 30, table.stream());
            helper.assertFalse(offer.stream().anyMatch(e -> e.enchantment.is(RunicTabletItem.AWAKENING)),
                    "An iron pickaxe was offered Awakening");
        }
        helper.succeed();
    }

    /** Once enchanted, the tablet becomes an Awakened Tablet in the player's inventory, without the enchantment. */
    @GameTest(template = "empty")
    public static void awakenedTabletTransforms(GameTestHelper helper) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        ItemStack tablet = new ItemStack(ModItems.RUNIC_TABLET.get());
        tablet.enchant(enchantments(helper).getHolderOrThrow(RunicTabletItem.AWAKENING), 1);
        player.getInventory().setItem(3, tablet);

        tablet.inventoryTick(helper.getLevel(), player, 3, false);

        ItemStack result = player.getInventory().getItem(3);
        helper.assertTrue(result.is(ModItems.AWAKENED_TABLET.get()), "Slot holds " + result + " instead of an Awakened Tablet");
        helper.assertTrue(result.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY).isEmpty(),
                "Awakened Tablet kept its enchantments");
        helper.succeed();
    }
}
