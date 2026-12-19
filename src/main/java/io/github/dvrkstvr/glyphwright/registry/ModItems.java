// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.registry;

import io.github.dvrkstvr.glyphwright.Glyphwright;
import io.github.dvrkstvr.glyphwright.tool.GlyphToolItem;
import io.github.dvrkstvr.glyphwright.tool.RunicTabletItem;
import io.github.dvrkstvr.glyphwright.tool.ToolTier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModItems {
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Glyphwright.MOD_ID);

    /** Tier 1: crafted from vanilla items, costs hunger. */
    public static final DeferredItem<RunicTabletItem> RUNIC_TABLET = ITEMS.register("runic_tablet",
            () -> new RunicTabletItem(new Item.Properties().stacksTo(1)));

    /** Tier 2: a Runic Tablet that received the Awakening enchantment, costs XP. */
    public static final DeferredItem<GlyphToolItem> AWAKENED_TABLET = ITEMS.register("awakened_tablet",
            () -> new GlyphToolItem(ToolTier.AWAKENED, new Item.Properties().stacksTo(1).rarity(Rarity.UNCOMMON)));

    /** Tier 3: the tech device, costs FE only, accepts upgrade modules. */
    public static final DeferredItem<GlyphToolItem> ARCANE_ENGINE = ITEMS.register("arcane_engine",
            () -> new GlyphToolItem(ToolTier.ARCANE, new Item.Properties().stacksTo(1).rarity(Rarity.RARE)));

    /** Creative: no costs, generates blocks, everything unlocked. */
    public static final DeferredItem<GlyphToolItem> CREATIVE_CODEX = ITEMS.register("creative_codex",
            () -> new GlyphToolItem(ToolTier.CREATIVE, new Item.Properties().stacksTo(1).rarity(Rarity.EPIC)));

    private ModItems() {}
}
