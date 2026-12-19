// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.client;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.dvrkstvr.glyphwright.Glyphwright;
import io.github.dvrkstvr.glyphwright.network.SetRadiusPayload;
import io.github.dvrkstvr.glyphwright.tool.GlyphToolItem;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

/** Keybinds, rebindable under Options → Controls → Glyphwright. */
public final class ModKeys {
    private static final String CATEGORY = "key.categories.glyphwright";

    public static final KeyMapping RADIUS_UP = new KeyMapping("key.glyphwright.radius_up",
            KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_RIGHT_BRACKET, CATEGORY);
    public static final KeyMapping RADIUS_DOWN = new KeyMapping("key.glyphwright.radius_down",
            KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_LEFT_BRACKET, CATEGORY);

    private ModKeys() {}

    @EventBusSubscriber(modid = Glyphwright.MOD_ID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class Registration {
        private Registration() {}

        @SubscribeEvent
        public static void register(RegisterKeyMappingsEvent event) {
            event.register(RADIUS_UP);
            event.register(RADIUS_DOWN);
        }
    }

    @EventBusSubscriber(modid = Glyphwright.MOD_ID, value = Dist.CLIENT)
    public static final class Handler {
        private Handler() {}

        @SubscribeEvent
        public static void onClientTick(ClientTickEvent.Post event) {
            Minecraft mc = Minecraft.getInstance();
            boolean holdingTool = mc.player != null && mc.player.getMainHandItem().getItem() instanceof GlyphToolItem
                    && GlyphToolItem.shape(mc.player.getMainHandItem()).isBrush();
            while (RADIUS_UP.consumeClick()) {
                if (holdingTool) PacketDistributor.sendToServer(new SetRadiusPayload(1));
            }
            while (RADIUS_DOWN.consumeClick()) {
                if (holdingTool) PacketDistributor.sendToServer(new SetRadiusPayload(-1));
            }
        }
    }
}
