// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.gametest;

import io.github.dvrkstvr.glyphwright.Glyphwright;
import io.github.dvrkstvr.glyphwright.registry.ModItems;
import io.github.dvrkstvr.glyphwright.tool.DormantGlyphItem;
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
 * Checks the Dormant Glyph → Kindled Glyph step without a person at the enchanting table:
 * the table offers Kindling, and a kindled glyph turns into the next tier.
 * Run with {@code ./gradlew runGameTestServer} (CI does this on every push).
 */
@GameTestHolder(Glyphwright.MOD_ID)
@PrefixGameTestTemplate(false)
public final class KindlingTests {
    private KindlingTests() {}

    private static Registry<Enchantment> enchantments(GameTestHelper helper) {
        return helper.getLevel().registryAccess().registryOrThrow(Registries.ENCHANTMENT);
    }

    /** The enchanting table rolls Kindling for a Dormant Glyph at every table level from 1 to 30. */
    @GameTest(template = "empty")
    public static void enchantingTableOffersKindling(GameTestHelper helper) {
        Registry<Enchantment> registry = enchantments(helper);
        Holder<Enchantment> kindling = registry.getHolderOrThrow(DormantGlyphItem.KINDLING);
        HolderSet.Named<Enchantment> table = registry.getTag(EnchantmentTags.IN_ENCHANTING_TABLE).orElseThrow();
        helper.assertTrue(table.contains(kindling), "Kindling is not in #minecraft:in_enchanting_table");

        ItemStack glyph = new ItemStack(ModItems.DORMANT_GLYPH.get());
        helper.assertTrue(glyph.isEnchantable(), "Dormant Glyph is not enchantable");
        helper.assertTrue(glyph.isPrimaryItemFor(kindling), "Dormant Glyph is not a primary item for Kindling");

        RandomSource random = RandomSource.create(1234);
        for (int level = 1; level <= 30; level++) {
            for (int roll = 0; roll < 20; roll++) {
                List<EnchantmentInstance> offer = EnchantmentHelper.selectEnchantment(random, glyph, level, table.stream());
                boolean found = offer.stream().anyMatch(e -> e.enchantment.is(DormantGlyphItem.KINDLING));
                helper.assertTrue(found, "Table level " + level + " offered " + offer + " instead of Kindling");
            }
        }

        // Ordinary tools must never be offered Kindling.
        ItemStack pickaxe = new ItemStack(Items.IRON_PICKAXE);
        for (int roll = 0; roll < 50; roll++) {
            List<EnchantmentInstance> offer = EnchantmentHelper.selectEnchantment(random, pickaxe, 30, table.stream());
            helper.assertFalse(offer.stream().anyMatch(e -> e.enchantment.is(DormantGlyphItem.KINDLING)),
                    "An iron pickaxe was offered Kindling");
        }
        helper.succeed();
    }

    /** Once enchanted, the tablet becomes a Kindled Glyph in the player's inventory, without the enchantment. */
    @GameTest(template = "empty")
    public static void kindledGlyphTransforms(GameTestHelper helper) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        ItemStack glyph = new ItemStack(ModItems.DORMANT_GLYPH.get());
        glyph.enchant(enchantments(helper).getHolderOrThrow(DormantGlyphItem.KINDLING), 1);
        player.getInventory().setItem(3, glyph);

        glyph.inventoryTick(helper.getLevel(), player, 3, false);

        ItemStack result = player.getInventory().getItem(3);
        helper.assertTrue(result.is(ModItems.KINDLED_GLYPH.get()), "Slot holds " + result + " instead of a Kindled Glyph");
        helper.assertTrue(result.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY).isEmpty(),
                "Kindled Glyph kept its enchantments");
        helper.succeed();
    }
}
