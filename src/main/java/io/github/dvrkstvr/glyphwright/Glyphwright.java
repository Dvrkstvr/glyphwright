// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright;

import com.mojang.logging.LogUtils;
import io.github.dvrkstvr.glyphwright.blueprint.Board;
import io.github.dvrkstvr.glyphwright.blueprint.DesignMode;
import io.github.dvrkstvr.glyphwright.engine.BuildEngine;
import io.github.dvrkstvr.glyphwright.network.ModNetwork;
import io.github.dvrkstvr.glyphwright.registry.ModAttachments;
import io.github.dvrkstvr.glyphwright.registry.ModCapabilities;
import io.github.dvrkstvr.glyphwright.registry.ModCreativeTabs;
import io.github.dvrkstvr.glyphwright.registry.ModDataComponents;
import io.github.dvrkstvr.glyphwright.registry.ModItems;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;

/**
 * Glyphwright: a survival-friendly building tool that starts as a dormant stone glyph
 * and is kindled, empowered and ascended as you progress.
 */
@Mod(Glyphwright.MOD_ID)
public final class Glyphwright {
    public static final String MOD_ID = "glyphwright";
    public static final Logger LOGGER = LogUtils.getLogger();

    public Glyphwright(IEventBus modBus, ModContainer container) {
        ModDataComponents.REGISTER.register(modBus);
        ModAttachments.REGISTER.register(modBus);
        ModItems.ITEMS.register(modBus);
        ModCreativeTabs.TABS.register(modBus);
        modBus.addListener(ModCapabilities::register);
        modBus.addListener(ModNetwork::register);

        container.registerConfig(ModConfig.Type.SERVER, GlyphwrightConfig.SPEC);
        container.registerConfig(ModConfig.Type.CLIENT, GlyphwrightClientConfig.SPEC);

        BuildEngine.registerEvents(NeoForge.EVENT_BUS);
        DesignMode.registerEvents(NeoForge.EVENT_BUS);
        Board.registerEvents(NeoForge.EVENT_BUS);
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }
}
