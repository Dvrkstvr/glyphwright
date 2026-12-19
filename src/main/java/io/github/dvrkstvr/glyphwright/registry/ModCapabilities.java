// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.registry;

import io.github.dvrkstvr.glyphwright.GlyphwrightConfig;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.energy.ComponentEnergyStorage;

public final class ModCapabilities {
    /** Lets any FE charger (Mekanism, Powah, Flux Networks...) fill the Arcane Engine. */
    public static void register(RegisterCapabilitiesEvent event) {
        event.registerItem(Capabilities.EnergyStorage.ITEM,
                (stack, ctx) -> new ComponentEnergyStorage(stack, ModDataComponents.ENERGY.get(),
                        GlyphwrightConfig.ARCANE_CAPACITY.get()),
                ModItems.ARCANE_ENGINE.get());
    }

    private ModCapabilities() {}
}
