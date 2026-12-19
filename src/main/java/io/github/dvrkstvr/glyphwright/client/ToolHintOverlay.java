// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.client;

import io.github.dvrkstvr.glyphwright.Glyphwright;
import io.github.dvrkstvr.glyphwright.GlyphwrightClientConfig;
import io.github.dvrkstvr.glyphwright.blueprint.BlueprintBuilder;
import io.github.dvrkstvr.glyphwright.blueprint.ClientBlueprint;
import io.github.dvrkstvr.glyphwright.engine.Clipboard;
import io.github.dvrkstvr.glyphwright.engine.PasteSettings;
import io.github.dvrkstvr.glyphwright.engine.ShapeMode;
import io.github.dvrkstvr.glyphwright.registry.ModDataComponents;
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
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.phys.Vec3;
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
        if (p.design()) return designLines(p);
        if (p.build() != null) return buildLines(p);
        if (p.shape().isClipboard()) return clipboardLines(p);
        List<Component> out = new ArrayList<>();

        // Shape and block.
        Component blockPart;
        if (p.shape() == ShapeMode.TERRAIN) {
            // The terrain brush builds from the ground's own layers (or an off-hand top layer).
            Component what = Component.translatable(GlyphToolItem.terrainLower(p.held()) ? "hud.glyphwright.terrain_lower" : "hud.glyphwright.terrain_raise");
            blockPart = p.block() == null ? what.copy().withStyle(ChatFormatting.WHITE)
                    : Component.translatable("hud.glyphwright.terrain_top", what, p.block().getDescription()).withStyle(ChatFormatting.WHITE);
        } else if (p.block() == null) {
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
        if (p.shape() == ShapeMode.MOVE) {
            out.add(Component.translatable("hud.glyphwright.move_design_only").withStyle(ChatFormatting.GRAY));
        } else if (plan == null && (p.shape().isBrush() || p.shape() == ShapeMode.SINGLE)) {
            out.add(Component.translatable(p.shape().isBrush() ? "hud.glyphwright.out_of_range" : "hud.glyphwright.aim")
                    .withStyle(ChatFormatting.GRAY));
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
        } else if (p.shape() == ShapeMode.TERRAIN && plan.edits() == 0) {
            out.add(Component.translatable("hud.glyphwright.terrain_nothing").withStyle(ChatFormatting.GRAY));
        } else if (p.block() == null && plan.layers() == null && plan.blocksNeeded() > 0) {
            out.add(Component.translatable(p.shape() == ShapeMode.PAINT ? "hud.glyphwright.need_offhand" : "hud.glyphwright.need_block").withStyle(ChatFormatting.RED));
        } else if (p.missingBlocks()) {
            out.add((plan.layers() != null ? Component.translatable("hud.glyphwright.missing_layers")
                    : Component.translatable("hud.glyphwright.missing", plan.blocksNeeded(), p.affordable()))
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
        if (p.shape() == ShapeMode.TERRAIN) {
            out.add(Component.translatable("hud.glyphwright.terrain_keys", ModKeys.MIRROR.getTranslatedKeyMessage())
                    .withStyle(ChatFormatting.GRAY));
        }
        out.add(Component.translatable(p.anchor() == null ? "hud.glyphwright.sneak_undo" : "hud.glyphwright.sneak_clear")
                .withStyle(ChatFormatting.GRAY));
        out.add(Component.translatable("hud.glyphwright.design_key", ModKeys.DESIGN.getTranslatedKeyMessage(),
                ModKeys.BOARD.getTranslatedKeyMessage())
                .withStyle(ChatFormatting.DARK_AQUA));
        out.add(Component.translatable("hud.glyphwright.menu_key", ModKeys.MENU.getTranslatedKeyMessage())
                .withStyle(ChatFormatting.DARK_AQUA));
        return out;
    }

    private static List<Component> clipboardLines(ToolPreview p) {
        List<Component> out = new ArrayList<>();
        Clipboard clip = p.held().get(ModDataComponents.CLIPBOARD.get());
        PasteSettings settings = GlyphToolItem.pasteSettings(p.held());

        // Mode and clipboard / paste settings.
        MutableComponent head = p.shape().displayName().copy().withStyle(ChatFormatting.GOLD);
        Component sep = Component.literal(" · ").withStyle(ChatFormatting.DARK_GRAY);
        if (p.shape() == ShapeMode.COPY) {
            head.append(sep).append(clip == null
                    ? Component.translatable("hud.glyphwright.clipboard_empty").withStyle(ChatFormatting.GRAY)
                    : Component.translatable("hud.glyphwright.clipboard", clip.size()).withStyle(ChatFormatting.WHITE));
        } else {
            head.append(sep).append(Component.literal(settings.turns() * 90 + "°").withStyle(ChatFormatting.WHITE));
            if (settings.mirror()) {
                head.append(sep).append(Component.translatable("hud.glyphwright.mirrored").withStyle(ChatFormatting.WHITE));
            }
            if (p.shape() == ShapeMode.ARRAY) {
                head.append(sep).append(Component.literal("×" + settings.count()).withStyle(ChatFormatting.WHITE));
            }
        }
        out.add(head);

        // What the next right-click does.
        if (p.shape() == ShapeMode.COPY) {
            out.add(Component.translatable(p.anchor() == null ? "hud.glyphwright.copy_first" : "hud.glyphwright.copy_second")
                    .withStyle(ChatFormatting.AQUA));
        } else if (clip == null) {
            out.add(Component.translatable("hud.glyphwright.copy_needed").withStyle(ChatFormatting.GRAY));
        } else if (p.paste() == null) {
            out.add(Component.translatable("hud.glyphwright.aim").withStyle(ChatFormatting.GRAY));
        } else if (p.paste().refused()) {
            out.add(Component.translatable("hud.glyphwright.too_many", p.tool().tier().maxBlocks()).withStyle(ChatFormatting.RED));
        } else if (p.shortfall() != null) {
            out.add(Component.translatable("hud.glyphwright.short", p.shortfall().missing(), p.shortfall().item().getDescription())
                    .withStyle(ChatFormatting.RED));
        } else {
            out.add(Component.translatable("hud.glyphwright.click_paste", p.paste().placements().size())
                    .withStyle(ChatFormatting.AQUA));
        }

        // Keys.
        if (p.shape() != ShapeMode.COPY) {
            Component down = ModKeys.RADIUS_DOWN.getTranslatedKeyMessage();
            Component up = ModKeys.RADIUS_UP.getTranslatedKeyMessage();
            Component mirror = ModKeys.MIRROR.getTranslatedKeyMessage();
            out.add(Component.translatable(p.shape() == ShapeMode.ARRAY ? "hud.glyphwright.array_keys" : "hud.glyphwright.paste_keys",
                    down, up, mirror).withStyle(ChatFormatting.GRAY));
        }
        out.add(Component.translatable(p.anchor() == null ? "hud.glyphwright.sneak_undo" : "hud.glyphwright.sneak_clear")
                .withStyle(ChatFormatting.GRAY));
        out.add(Component.translatable("hud.glyphwright.design_key", ModKeys.DESIGN.getTranslatedKeyMessage(),
                ModKeys.BOARD.getTranslatedKeyMessage())
                .withStyle(ChatFormatting.DARK_AQUA));
        return out;
    }

    private static List<Component> designLines(ToolPreview p) {
        List<Component> out = new ArrayList<>();
        Component sep = Component.literal(" · ").withStyle(ChatFormatting.DARK_GRAY);
        ShapeMode shape = p.shape();

        Component shapePart = shape.isBrush()
                ? Component.translatable("hud.glyphwright.brush", shape.displayName(), GlyphToolItem.radius(p.held()))
                : shape.displayName();
        MutableComponent head = Component.translatable("hud.glyphwright.design").withStyle(ChatFormatting.AQUA)
                .append(sep).append(shapePart.copy().withStyle(ChatFormatting.GOLD));
        if (!shape.isClipboard() && shape != ShapeMode.MOVE) {
            head.append(sep).append(p.block() == null
                    ? Component.translatable("hud.glyphwright.no_block").withStyle(ChatFormatting.GRAY)
                    : p.block().getDescription().copy().withStyle(ChatFormatting.WHITE));
        }
        out.add(head);

        out.add(designAction(p));

        out.add(Component.translatable("hud.glyphwright.design_mouse", ModKeys.PICKER.getTranslatedKeyMessage())
                .withStyle(ChatFormatting.GRAY));
        Vec3 offset = Minecraft.getInstance().player.position().subtract(ClientBlueprint.entry());
        out.add(Component.translatable("hud.glyphwright.design_keys", ModKeys.DESIGN_UNDO.getTranslatedKeyMessage(),
                ModKeys.DESIGN.getTranslatedKeyMessage(), (int) offset.length(), ClientBlueprint.maxDistance())
                .withStyle(ChatFormatting.GRAY));
        out.add(Component.translatable("hud.glyphwright.blueprint_count", ClientBlueprint.ghosts().size())
                .withStyle(ChatFormatting.DARK_AQUA));
        return out;
    }

    private static Component designAction(ToolPreview p) {
        ShapeMode shape = p.shape();
        if (shape.isTerrain()) return Component.translatable("hud.glyphwright.design_no_terrain").withStyle(ChatFormatting.GRAY);
        if (shape == ShapeMode.COPY) {
            return Component.translatable(p.anchor() == null ? "hud.glyphwright.design_copy_first" : "hud.glyphwright.copy_second")
                    .withStyle(ChatFormatting.AQUA);
        }
        if (shape == ShapeMode.PASTE || shape == ShapeMode.ARRAY) {
            if (p.held().get(ModDataComponents.CLIPBOARD.get()) == null) {
                return Component.translatable("hud.glyphwright.copy_needed").withStyle(ChatFormatting.GRAY);
            }
            if (p.paste() == null) return Component.translatable("hud.glyphwright.aim").withStyle(ChatFormatting.GRAY);
            if (p.paste().refused()) return Component.translatable("hud.glyphwright.design_too_many").withStyle(ChatFormatting.RED);
            return ghosts(p.paste().placements().size());
        }
        if (shape == ShapeMode.MOVE) {
            if (p.plan() == null) return Component.translatable("hud.glyphwright.move_aim").withStyle(ChatFormatting.GRAY);
            if (p.plan().refused()) return Component.translatable("hud.glyphwright.design_too_many").withStyle(ChatFormatting.RED);
            return Component.translatable("hud.glyphwright.move_pick", p.plan().positions().size()).withStyle(ChatFormatting.GOLD);
        }
        if (p.block() == null) {
            return Component.translatable("hud.glyphwright.design_need_block", ModKeys.PICKER.getTranslatedKeyMessage())
                    .withStyle(ChatFormatting.RED);
        }
        if (!p.aiming()) return Component.translatable("hud.glyphwright.aim").withStyle(ChatFormatting.GRAY);
        if (p.plan() == null) return Component.translatable("hud.glyphwright.click_set_start").withStyle(ChatFormatting.AQUA);
        if (p.plan().refused()) {
            String key = switch (p.plan().problem()) {
                case TOO_MANY_BLOCKS -> "hud.glyphwright.design_too_many";
                case TOO_LARGE_AREA -> "hud.glyphwright.too_far";
                default -> "hud.glyphwright.not_loaded";
            };
            return Component.translatable(key, 0).withStyle(ChatFormatting.RED);
        }
        return ghosts(p.plan().positions().size());
    }

    private static Component ghosts(int n) {
        return n == 0
                ? Component.translatable("hud.glyphwright.design_nothing").withStyle(ChatFormatting.GRAY)
                : Component.translatable("hud.glyphwright.design_place", n).withStyle(ChatFormatting.AQUA);
    }

    private static List<Component> buildLines(ToolPreview p) {
        List<Component> out = new ArrayList<>();
        BlueprintBuilder.Plan build = p.build();
        Component sep = Component.literal(" · ").withStyle(ChatFormatting.DARK_GRAY);
        MutableComponent head = Component.translatable("hud.glyphwright.blueprint").withStyle(ChatFormatting.AQUA);
        if (p.block() != null) head.append(sep).append(p.block().getDescription().copy().withStyle(ChatFormatting.WHITE));
        out.add(head);
        if (build.nothing()) {
            out.add(build.shortItem() == null
                    ? Component.translatable("hud.glyphwright.aim").withStyle(ChatFormatting.GRAY)
                    : Component.translatable("hud.glyphwright.build_missing", build.shortItem().getDescription())
                            .withStyle(ChatFormatting.RED));
        } else {
            out.add(Component.translatable("hud.glyphwright.build_click", build.placements().size()).withStyle(ChatFormatting.GREEN));
            if (build.shortItem() != null) {
                out.add(Component.translatable("hud.glyphwright.build_short", build.shortBy(), build.shortItem().getDescription())
                        .withStyle(ChatFormatting.GOLD));
            }
        }
        out.add(Component.translatable("hud.glyphwright.sneak_undo").withStyle(ChatFormatting.GRAY));
        out.add(Component.translatable("hud.glyphwright.blueprint_count", ClientBlueprint.ghosts().size())
                .withStyle(ChatFormatting.DARK_AQUA));
        return out;
    }
}
