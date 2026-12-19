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
                    .icon(() -> ModItems.RUNIC_TABLET.get().getDefaultInstance())
                    .displayItems((params, output) -> {
                        output.accept(ModItems.RUNIC_TABLET.get());
                        output.accept(ModItems.AWAKENED_TABLET.get());
                        output.accept(ModItems.ARCANE_ENGINE.get());
                        output.accept(ModItems.CREATIVE_CODEX.get());
                    })
                    .build());

    private ModCreativeTabs() {}
}
