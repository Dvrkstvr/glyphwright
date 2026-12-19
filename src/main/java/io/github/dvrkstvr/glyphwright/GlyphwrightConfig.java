// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright;

import io.github.dvrkstvr.glyphwright.engine.Clipboard;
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

    public static final ModConfigSpec.IntValue CLIPBOARD_MAX_BLOCKS = BUILDER
            .comment("Most blocks one copy can hold (it is stored on the tool item, so keep it moderate).")
            .defineInRange("clipboard.maxBlocks", 4096, 1, Clipboard.HARD_MAX_BLOCKS);

    public static final ModConfigSpec.IntValue BLUEPRINT_MAX_GHOSTS = BUILDER
            .comment("Most ghost blocks one player's blueprint can hold per dimension.")
            .defineInRange("blueprint.maxGhosts", 32_768, 1, 262_144);
    public static final ModConfigSpec.IntValue DESIGN_MAX_PER_ACTION = BUILDER
            .comment("Most ghosts one Design-mode click can add (shapes, pastes).")
            .defineInRange("design.maxPerAction", 8192, 1, 65_536);
    public static final ModConfigSpec.IntValue DESIGN_MAX_DISTANCE = BUILDER
            .comment("How far (in blocks) you can fly from where you entered Design mode.")
            .defineInRange("design.maxDistance", 96, 8, 1024);

    public static final ModConfigSpec.IntValue DORMANT_MAX_BLOCKS = BUILDER
            .comment("Most blocks a Dormant Glyph can place in one action.")
            .defineInRange("tiers.dormant.maxBlocks", 16, 1, 1_000_000);
    public static final ModConfigSpec.DoubleValue DORMANT_EXHAUSTION_PER_BLOCK = BUILDER
            .comment("Food exhaustion per block placed by the Dormant Glyph (4.0 = one hunger point).")
            .defineInRange("tiers.dormant.exhaustionPerBlock", 0.5, 0.0, 40.0);

    public static final ModConfigSpec.IntValue KINDLED_MAX_BLOCKS = BUILDER
            .defineInRange("tiers.kindled.maxBlocks", 64, 1, 1_000_000);
    public static final ModConfigSpec.IntValue KINDLED_XP_PER_BLOCK = BUILDER
            .comment("Experience points (not levels) per block placed by the Kindled Glyph.")
            .defineInRange("tiers.kindled.xpPerBlock", 1, 0, 1000);

    public static final ModConfigSpec.IntValue EMPOWERED_MAX_BLOCKS = BUILDER
            .defineInRange("tiers.empowered.maxBlocks", 256, 1, 1_000_000);
    public static final ModConfigSpec.IntValue EMPOWERED_FE_PER_BLOCK = BUILDER
            .comment("Forge Energy per block placed by the Empowered Glyph.")
            .defineInRange("tiers.empowered.fePerBlock", 200, 0, 1_000_000);
    public static final ModConfigSpec.IntValue EMPOWERED_CAPACITY = BUILDER
            .defineInRange("tiers.empowered.capacity", 1_000_000, 1, Integer.MAX_VALUE);

    public static final ModConfigSpec.IntValue ASCENDED_MAX_BLOCKS = BUILDER
            .defineInRange("tiers.ascended.maxBlocks", 32_768, 1, 10_000_000);

    public static final ModConfigSpec SPEC = BUILDER.build();

    private GlyphwrightConfig() {}
}
