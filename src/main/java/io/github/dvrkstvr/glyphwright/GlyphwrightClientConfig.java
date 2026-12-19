// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Per-player display options (config/glyphwright-client.toml). */
public final class GlyphwrightClientConfig {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    public static final ModConfigSpec.BooleanValue SHOW_HINTS = BUILDER
            .comment("Show the shape, block count and controls next to the hotbar while holding a Glyphwright tool.")
            .define("hud.showHints", true);

    public static final ModConfigSpec SPEC = BUILDER.build();

    private GlyphwrightClientConfig() {}
}
