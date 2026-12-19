// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.client;

import io.github.dvrkstvr.glyphwright.Glyphwright;
import io.github.dvrkstvr.glyphwright.network.CycleShapePayload;
import io.github.dvrkstvr.glyphwright.tool.GlyphToolItem;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** Sneak + mouse wheel while holding a tool cycles its shape instead of the hotbar slot. */
@EventBusSubscriber(modid = Glyphwright.MOD_ID, value = Dist.CLIENT)
public final class ToolInputHandler {
    private ToolInputHandler() {}

    @SubscribeEvent
    public static void onScroll(InputEvent.MouseScrollingEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.screen != null || !mc.player.isShiftKeyDown()) return;
        if (!(mc.player.getMainHandItem().getItem() instanceof GlyphToolItem)) return;
        double delta = event.getScrollDeltaY();
        if (delta == 0) return;
        // Wheel up = previous shape, wheel down = next, matching how the hotbar scrolls.
        PacketDistributor.sendToServer(new CycleShapePayload(delta > 0 ? -1 : 1));
        event.setCanceled(true);
    }
}
