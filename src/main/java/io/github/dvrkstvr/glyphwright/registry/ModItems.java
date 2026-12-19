// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.registry;

import io.github.dvrkstvr.glyphwright.Glyphwright;
import io.github.dvrkstvr.glyphwright.tool.GlyphToolItem;
import io.github.dvrkstvr.glyphwright.tool.DormantGlyphItem;
import io.github.dvrkstvr.glyphwright.tool.ToolTier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModItems {
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Glyphwright.MOD_ID);

    /** Tier 1: crafted from vanilla items, costs hunger. */
    public static final DeferredItem<DormantGlyphItem> DORMANT_GLYPH = ITEMS.register("dormant_glyph",
            () -> new DormantGlyphItem(new Item.Properties().stacksTo(1)));

    /** Tier 2: a Dormant Glyph that received the Kindling enchantment, costs XP. */
    public static final DeferredItem<GlyphToolItem> KINDLED_GLYPH = ITEMS.register("kindled_glyph",
            () -> new GlyphToolItem(ToolTier.KINDLED, new Item.Properties().stacksTo(1).rarity(Rarity.UNCOMMON)));

    /** Tier 3: the tech device, costs FE only, accepts upgrade modules. */
    public static final DeferredItem<GlyphToolItem> EMPOWERED_GLYPH = ITEMS.register("empowered_glyph",
            () -> new GlyphToolItem(ToolTier.EMPOWERED, new Item.Properties().stacksTo(1).rarity(Rarity.RARE)));

    /** Ascended (creative): no costs, generates blocks, everything unlocked. */
    public static final DeferredItem<GlyphToolItem> ASCENDED_GLYPH = ITEMS.register("ascended_glyph",
            () -> new GlyphToolItem(ToolTier.ASCENDED, new Item.Properties().stacksTo(1).rarity(Rarity.EPIC)));

    static {
        // Items were renamed in 0.6.0; keep tools from older worlds instead of deleting them.
        ITEMS.addAlias(Glyphwright.id("runic_tablet"), Glyphwright.id("dormant_glyph"));
        ITEMS.addAlias(Glyphwright.id("awakened_tablet"), Glyphwright.id("kindled_glyph"));
        ITEMS.addAlias(Glyphwright.id("arcane_engine"), Glyphwright.id("empowered_glyph"));
        ITEMS.addAlias(Glyphwright.id("creative_codex"), Glyphwright.id("ascended_glyph"));
    }

    private ModItems() {}
}
