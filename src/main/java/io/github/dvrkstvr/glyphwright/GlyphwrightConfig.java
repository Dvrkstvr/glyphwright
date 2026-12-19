// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Server-side balance knobs. Pack makers can re-gate every tier from here. */
public final class GlyphwrightConfig {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    public static final ModConfigSpec.IntValue BLOCKS_PER_TICK = BUILDER
            .comment("How many blocks the build engine may place per player per server tick.")
            .defineInRange("engine.blocksPerTick", 32, 1, 4096);

    public static final ModConfigSpec.IntValue UNDO_HISTORY = BUILDER
            .comment("How many build actions each player can undo.")
            .defineInRange("engine.undoHistory", 16, 0, 256);

    public static final ModConfigSpec.IntValue BRUSH_RANGE = BUILDER
            .comment("How far away (in blocks) brushes can reach.")
            .defineInRange("brushes.range", 64, 4, 256);
    public static final ModConfigSpec.IntValue BRUSH_MAX_RADIUS = BUILDER
            .comment("Largest brush radius players can pick (the tier's block limit still applies).")
            .defineInRange("brushes.maxRadius", 8, 1, 32);

    public static final ModConfigSpec.IntValue RUNIC_MAX_BLOCKS = BUILDER
            .comment("Most blocks a Runic Tablet can place in one action.")
            .defineInRange("tiers.runic.maxBlocks", 16, 1, 1_000_000);
    public static final ModConfigSpec.DoubleValue RUNIC_EXHAUSTION_PER_BLOCK = BUILDER
            .comment("Food exhaustion per block placed by the Runic Tablet (4.0 = one hunger point).")
            .defineInRange("tiers.runic.exhaustionPerBlock", 0.5, 0.0, 40.0);

    public static final ModConfigSpec.IntValue AWAKENED_MAX_BLOCKS = BUILDER
            .defineInRange("tiers.awakened.maxBlocks", 64, 1, 1_000_000);
    public static final ModConfigSpec.IntValue AWAKENED_XP_PER_BLOCK = BUILDER
            .comment("Experience points (not levels) per block placed by the Awakened Tablet.")
            .defineInRange("tiers.awakened.xpPerBlock", 1, 0, 1000);

    public static final ModConfigSpec.IntValue ARCANE_MAX_BLOCKS = BUILDER
            .defineInRange("tiers.arcane.maxBlocks", 256, 1, 1_000_000);
    public static final ModConfigSpec.IntValue ARCANE_FE_PER_BLOCK = BUILDER
            .comment("Forge Energy per block placed by the Arcane Engine.")
            .defineInRange("tiers.arcane.fePerBlock", 200, 0, 1_000_000);
    public static final ModConfigSpec.IntValue ARCANE_CAPACITY = BUILDER
            .defineInRange("tiers.arcane.capacity", 1_000_000, 1, Integer.MAX_VALUE);

    public static final ModConfigSpec.IntValue CREATIVE_MAX_BLOCKS = BUILDER
            .defineInRange("tiers.creative.maxBlocks", 32_768, 1, 10_000_000);

    public static final ModConfigSpec SPEC = BUILDER.build();

    private GlyphwrightConfig() {}
}
