// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.registry;

import io.github.dvrkstvr.glyphwright.Glyphwright;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModCreativeTabs {
    public static final DeferredRegister<CreativeModeTab> TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, Glyphwright.MOD_ID);

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> MAIN = TABS.register("main",
            () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.glyphwright"))
                    .icon(() -> ModItems.DORMANT_GLYPH.get().getDefaultInstance())
                    .displayItems((params, output) -> {
                        output.accept(ModItems.DORMANT_GLYPH.get());
                        output.accept(ModItems.KINDLED_GLYPH.get());
                        output.accept(ModItems.EMPOWERED_GLYPH.get());
                        output.accept(ModItems.ASCENDED_GLYPH.get());
                    })
                    .build());

    private ModCreativeTabs() {}
}
