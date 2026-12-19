// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.tool;

import io.github.dvrkstvr.glyphwright.GlyphwrightConfig;
import io.github.dvrkstvr.glyphwright.engine.EditRules;
import io.github.dvrkstvr.glyphwright.engine.cost.CostPolicy;
import io.github.dvrkstvr.glyphwright.engine.cost.EnergyCost;
import io.github.dvrkstvr.glyphwright.engine.cost.FreeCost;
import io.github.dvrkstvr.glyphwright.engine.cost.HungerCost;
import io.github.dvrkstvr.glyphwright.engine.cost.XpCost;
import io.github.dvrkstvr.glyphwright.engine.source.BlockSource;
import io.github.dvrkstvr.glyphwright.engine.source.CreativeSource;
import io.github.dvrkstvr.glyphwright.engine.source.PlayerInventorySource;
import java.util.function.IntSupplier;
import net.minecraft.world.item.Tiers;

/**
 * The progression ladder, from carved stone to machine. Each tier only differs in what it costs,
 * where blocks come from, and how much one action may do.
 */
public enum ToolTier {
    DORMANT(GlyphwrightConfig.DORMANT_MAX_BLOCKS::get, HungerCost.INSTANCE, PlayerInventorySource.INSTANCE,
            new EditRules(Tiers.STONE, EditRules.Drops.WORLD)),
    KINDLED(GlyphwrightConfig.KINDLED_MAX_BLOCKS::get, XpCost.INSTANCE, PlayerInventorySource.INSTANCE,
            new EditRules(Tiers.IRON, EditRules.Drops.INVENTORY)),
    // TODO: send drops to a linked AE2 / Refined Storage terminal once the link module exists.
    EMPOWERED(GlyphwrightConfig.EMPOWERED_MAX_BLOCKS::get, EnergyCost.INSTANCE, PlayerInventorySource.INSTANCE,
            new EditRules(Tiers.NETHERITE, EditRules.Drops.INVENTORY)),
    ASCENDED(GlyphwrightConfig.ASCENDED_MAX_BLOCKS::get, FreeCost.INSTANCE, CreativeSource.INSTANCE,
            new EditRules(Tiers.NETHERITE, EditRules.Drops.NONE));

    private final IntSupplier maxBlocks;
    private final CostPolicy cost;
    private final BlockSource source;
    private final EditRules rules;

    ToolTier(IntSupplier maxBlocks, CostPolicy cost, BlockSource source, EditRules rules) {
        this.maxBlocks = maxBlocks;
        this.cost = cost;
        this.source = source;
        this.rules = rules;
    }

    /** What this tier can break with terrain brushes, and where the drops go. */
    public EditRules rules() {
        return rules;
    }

    public int maxBlocks() {
        return maxBlocks.getAsInt();
    }

    public CostPolicy cost() {
        return cost;
    }

    public BlockSource source() {
        return source;
    }
}
