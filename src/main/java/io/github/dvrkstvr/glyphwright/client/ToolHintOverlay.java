// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.client;

import io.github.dvrkstvr.glyphwright.Glyphwright;
import io.github.dvrkstvr.glyphwright.GlyphwrightClientConfig;
import io.github.dvrkstvr.glyphwright.engine.ShapeMode;
import io.github.dvrkstvr.glyphwright.engine.Shapes;
import io.github.dvrkstvr.glyphwright.tool.GlyphToolItem;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

/**
 * A small hint block left of the hotbar while you hold a tool: current shape, the block it will
 * place and how many you have, what the next click does, and the sneak controls.
 * Turn it off with {@code hud.showHints} in glyphwright-client.toml.
 */
@EventBusSubscriber(modid = Glyphwright.MOD_ID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ToolHintOverlay {
    private static final int LINE_HEIGHT = 10;
    /** Hotbar half-width (91) plus room for the off-hand slot. */
    private static final int HOTBAR_CLEARANCE = 91 + 32;

    private ToolHintOverlay() {}

    @SubscribeEvent
    public static void register(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.HOTBAR, Glyphwright.id("tool_hints"), ToolHintOverlay::render);
    }

    private static void render(GuiGraphics graphics, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui || mc.player == null || mc.player.isSpectator()) return;
        if (!GlyphwrightClientConfig.SHOW_HINTS.get()) return;
        ToolPreview preview = ToolPreview.current(mc);
        if (preview == null) return;

        Font font = mc.font;
        int right = graphics.guiWidth() / 2 - HOTBAR_CLEARANCE;
        if (right < 40) return; // No room beside the hotbar at this GUI scale.
        // Wrap long lines (big GUI scale, long modded block names) instead of running into the hotbar.
        List<FormattedCharSequence> rows = new ArrayList<>();
        for (Component line : lines(preview)) rows.addAll(font.split(line, right - 2));
        int y = graphics.guiHeight() - 4 - rows.size() * LINE_HEIGHT;
        for (FormattedCharSequence row : rows) {
            graphics.drawString(font, row, right - font.width(row), y, 0xFFFFFF, true);
            y += LINE_HEIGHT;
        }
    }

    static List<Component> lines(ToolPreview p) {
        List<Component> out = new ArrayList<>();

        // Shape and block.
        Component blockPart;
        if (p.block() == null) {
            blockPart = Component.translatable("hud.glyphwright.no_block").withStyle(ChatFormatting.GRAY);
        } else if (p.free()) {
            blockPart = p.block().getDescription().copy().withStyle(ChatFormatting.WHITE);
        } else {
            blockPart = Component.translatable("hud.glyphwright.block_count", p.block().getDescription(), p.affordable())
                    .withStyle(ChatFormatting.WHITE);
        }
        Component shapePart = p.shape().isBrush()
                ? Component.translatable("hud.glyphwright.brush", p.shape().displayName(), GlyphToolItem.radius(p.held()))
                : p.shape().displayName();
        out.add(Component.empty()
                .append(shapePart.copy().withStyle(ChatFormatting.GOLD))
                .append(Component.literal(" · ").withStyle(ChatFormatting.DARK_GRAY))
                .append(blockPart));

        // What the next right-click does.
        Shapes.Plan plan = p.plan();
        if (plan == null && p.shape().isBrush()) {
            out.add(Component.translatable("hud.glyphwright.out_of_range").withStyle(ChatFormatting.GRAY));
        } else if (plan == null) {
            out.add(Component.translatable("hud.glyphwright.click_set_start").withStyle(ChatFormatting.AQUA));
        } else if (plan.refused()) {
            String key = switch (plan.problem()) {
                case TOO_MANY_BLOCKS -> "hud.glyphwright.too_many";
                case TOO_LARGE_AREA -> "hud.glyphwright.too_far";
                default -> "hud.glyphwright.not_loaded";
            };
            out.add(Component.translatable(key, p.tool().tier().maxBlocks()).withStyle(ChatFormatting.RED));
        } else if (!p.aiming()) {
            out.add(Component.translatable("hud.glyphwright.aim").withStyle(ChatFormatting.GRAY));
        } else if (p.block() == null && plan.blocksNeeded() > 0) {
            out.add(Component.translatable(p.shape() == ShapeMode.PAINT ? "hud.glyphwright.need_offhand" : "hud.glyphwright.need_block").withStyle(ChatFormatting.RED));
        } else if (p.missingBlocks()) {
            out.add(Component.translatable("hud.glyphwright.missing", plan.blocksNeeded(), p.affordable())
                    .withStyle(ChatFormatting.RED));
        } else {
            out.add(Component.translatable("hud.glyphwright.click_build", plan.edits())
                    .withStyle(ChatFormatting.AQUA));
        }

        // Sneak controls.
        if (p.shape().isBrush()) {
            out.add(Component.translatable("hud.glyphwright.radius_keys",
                    ModKeys.RADIUS_DOWN.getTranslatedKeyMessage(), ModKeys.RADIUS_UP.getTranslatedKeyMessage())
                    .withStyle(ChatFormatting.GRAY));
        }
        out.add(Component.translatable(p.anchor() == null ? "hud.glyphwright.sneak_undo" : "hud.glyphwright.sneak_clear")
                .withStyle(ChatFormatting.GRAY));
        return out;
    }
}
