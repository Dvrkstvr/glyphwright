// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.tool;

import io.github.dvrkstvr.glyphwright.GlyphwrightConfig;
import io.github.dvrkstvr.glyphwright.engine.cost.CostPolicy;
import io.github.dvrkstvr.glyphwright.engine.cost.EnergyCost;
import io.github.dvrkstvr.glyphwright.engine.cost.FreeCost;
import io.github.dvrkstvr.glyphwright.engine.cost.HungerCost;
import io.github.dvrkstvr.glyphwright.engine.cost.XpCost;
import io.github.dvrkstvr.glyphwright.engine.source.BlockSource;
import io.github.dvrkstvr.glyphwright.engine.source.CreativeSource;
import io.github.dvrkstvr.glyphwright.engine.source.PlayerInventorySource;
import java.util.function.IntSupplier;

/**
 * The progression ladder, from carved stone to machine. Each tier only differs in what it costs,
 * where blocks come from, and how much one action may do.
 */
public enum ToolTier {
    RUNIC(GlyphwrightConfig.RUNIC_MAX_BLOCKS::get, HungerCost.INSTANCE, PlayerInventorySource.INSTANCE),
    AWAKENED(GlyphwrightConfig.AWAKENED_MAX_BLOCKS::get, XpCost.INSTANCE, PlayerInventorySource.INSTANCE),
    ARCANE(GlyphwrightConfig.ARCANE_MAX_BLOCKS::get, EnergyCost.INSTANCE, PlayerInventorySource.INSTANCE),
    CREATIVE(GlyphwrightConfig.CREATIVE_MAX_BLOCKS::get, FreeCost.INSTANCE, CreativeSource.INSTANCE);

    private final IntSupplier maxBlocks;
    private final CostPolicy cost;
    private final BlockSource source;

    ToolTier(IntSupplier maxBlocks, CostPolicy cost, BlockSource source) {
        this.maxBlocks = maxBlocks;
        this.cost = cost;
        this.source = source;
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
