// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.client;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.dvrkstvr.glyphwright.Glyphwright;
import io.github.dvrkstvr.glyphwright.blueprint.ClientBlueprint;
import io.github.dvrkstvr.glyphwright.engine.ShapeMode;
import io.github.dvrkstvr.glyphwright.network.DesignActionPayload;
import io.github.dvrkstvr.glyphwright.network.DesignTogglePayload;
import io.github.dvrkstvr.glyphwright.network.ToolOptionPayload;
import io.github.dvrkstvr.glyphwright.tool.GlyphToolItem;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.client.settings.KeyModifier;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

/** Keybinds, rebindable under Options → Controls → Glyphwright. */
public final class ModKeys {
    private static final String CATEGORY = "key.categories.glyphwright";

    public static final KeyMapping RADIUS_UP = new KeyMapping("key.glyphwright.radius_up",
            KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_RIGHT_BRACKET, CATEGORY);
    public static final KeyMapping RADIUS_DOWN = new KeyMapping("key.glyphwright.radius_down",
            KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_LEFT_BRACKET, CATEGORY);
    public static final KeyMapping MIRROR = new KeyMapping("key.glyphwright.mirror",
            KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_BACKSLASH, CATEGORY);

    public static final KeyMapping DESIGN = new KeyMapping("key.glyphwright.design",
            KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_G, CATEGORY);
    public static final KeyMapping PICKER = new KeyMapping("key.glyphwright.picker",
            KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_Y, CATEGORY);
    public static final KeyMapping DESIGN_UNDO = new KeyMapping("key.glyphwright.design_undo",
            KeyConflictContext.IN_GAME, KeyModifier.CONTROL, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_Z, CATEGORY);

    public static final KeyMapping BOARD = new KeyMapping("key.glyphwright.board",
            KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_U, CATEGORY);

    public static final KeyMapping MENU = new KeyMapping("key.glyphwright.menu",
            KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_R, CATEGORY);

    private ModKeys() {}

    @EventBusSubscriber(modid = Glyphwright.MOD_ID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class Registration {
        private Registration() {}

        @SubscribeEvent
        public static void register(RegisterKeyMappingsEvent event) {
            event.register(RADIUS_UP);
            event.register(RADIUS_DOWN);
            event.register(MIRROR);
            event.register(DESIGN);
            event.register(PICKER);
            event.register(DESIGN_UNDO);
            event.register(BOARD);
            event.register(MENU);
        }
    }

    @EventBusSubscriber(modid = Glyphwright.MOD_ID, value = Dist.CLIENT)
    public static final class Handler {
        private Handler() {}

        @SubscribeEvent
        public static void onClientTick(ClientTickEvent.Post event) {
            Minecraft mc = Minecraft.getInstance();
            ShapeMode mode = mc.player != null && mc.player.getMainHandItem().getItem() instanceof GlyphToolItem
                    ? GlyphToolItem.shape(mc.player.getMainHandItem()) : null;
            boolean adjustable = mode != null && (mode.isBrush() || mode == ShapeMode.PASTE || mode == ShapeMode.ARRAY);
            // Sneak + [ / ] changes the array count; plain [ / ] the radius or the turn.
            int option = mode == ShapeMode.ARRAY && mc.player.isShiftKeyDown() ? ToolOptionPayload.ADJUST_ALT : ToolOptionPayload.ADJUST;
            while (RADIUS_UP.consumeClick()) {
                if (adjustable) PacketDistributor.sendToServer(new ToolOptionPayload(option, 1));
            }
            while (RADIUS_DOWN.consumeClick()) {
                if (adjustable) PacketDistributor.sendToServer(new ToolOptionPayload(option, -1));
            }
            boolean holding = mode != null;
            while (DESIGN.consumeClick()) {
                // Leaving always works; entering needs the tool in hand.
                if (holding || ClientBlueprint.designActive()) PacketDistributor.sendToServer(DesignTogglePayload.INSTANCE);
            }
            while (PICKER.consumeClick()) {
                if (holding && mc.screen == null) mc.setScreen(new BlockPickerScreen(mc.player.getMainHandItem()));
            }
            while (BOARD.consumeClick()) {
                if (holding && mc.screen == null) mc.setScreen(new BoardScreen());
            }
            while (DESIGN_UNDO.consumeClick()) {
                if (holding && ClientBlueprint.designActive()) {
                    PacketDistributor.sendToServer(new DesignActionPayload(DesignActionPayload.UNDO, BlockPos.ZERO, Direction.UP, 0, 0, 0));
                }
            }
            while (MENU.consumeClick()) {
                if (holding && mc.screen == null) mc.setScreen(new ToolMenuScreen());
            }
            while (MIRROR.consumeClick()) {
                if (mode == ShapeMode.PASTE || mode == ShapeMode.ARRAY || mode == ShapeMode.TERRAIN) {
                    PacketDistributor.sendToServer(new ToolOptionPayload(ToolOptionPayload.MIRROR, 1));
                }
            }
        }
    }
}
