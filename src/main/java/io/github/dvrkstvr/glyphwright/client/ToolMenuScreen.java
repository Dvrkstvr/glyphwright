// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.client;

import io.github.dvrkstvr.glyphwright.blueprint.ClientBlueprint;
import io.github.dvrkstvr.glyphwright.engine.PasteSettings;
import io.github.dvrkstvr.glyphwright.engine.ShapeMode;
import io.github.dvrkstvr.glyphwright.network.DesignTogglePayload;
import io.github.dvrkstvr.glyphwright.network.ToolOptionPayload;
import io.github.dvrkstvr.glyphwright.tool.GlyphToolItem;
import java.util.List;
import java.util.Objects;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The tool menu (R by default): every mode as a button, grouped, plus the options of the
 * current mode (radius, turn, mirror, count, raise or lower) and shortcuts to the block picker,
 * the blueprint board and Design mode. Picking a mode closes the menu; options keep it open.
 */
public final class ToolMenuScreen extends Screen {
    private static final int BUTTON_W = 62;
    private static final int BUTTON_H = 18;
    private static final int GAP = 4;
    private static final int COLS = 6;
    private static final int WIDTH = COLS * (BUTTON_W + GAP) - GAP + 16;
    private static final int SECTION_H = 34;

    private static final List<ShapeMode> BUILD = List.of(ShapeMode.SINGLE, ShapeMode.LINE, ShapeMode.WALL,
            ShapeMode.FLOOR, ShapeMode.BOX, ShapeMode.FILL);
    private static final List<ShapeMode> BRUSHES = List.of(ShapeMode.BALL, ShapeMode.DOME, ShapeMode.TERRAIN,
            ShapeMode.SMOOTH, ShapeMode.FLATTEN, ShapeMode.PAINT);
    private static final List<ShapeMode> CLIPBOARD = List.of(ShapeMode.COPY, ShapeMode.PASTE, ShapeMode.ARRAY,
            ShapeMode.MOVE);

    private int left;
    private int top;
    private int panelH;
    /** What the buttons were built for; they are rebuilt when the server confirms a change. */
    private Object shown;

    public ToolMenuScreen() {
        super(Component.translatable("screen.glyphwright.menu"));
    }

    private ItemStack held() {
        return minecraft == null || minecraft.player == null ? ItemStack.EMPTY : minecraft.player.getMainHandItem();
    }

    private Object snapshot(ItemStack held) {
        if (!(held.getItem() instanceof GlyphToolItem)) return null;
        return List.of(GlyphToolItem.shape(held), GlyphToolItem.radius(held), GlyphToolItem.pasteSettings(held),
                GlyphToolItem.terrainLower(held), ClientBlueprint.designActive());
    }

    @Override
    protected void init() {
        ItemStack held = held();
        shown = snapshot(held);
        if (shown == null) return;
        ShapeMode current = GlyphToolItem.shape(held);
        boolean design = ClientBlueprint.designActive();

        panelH = 3 * SECTION_H + SECTION_H + BUTTON_H + 40;
        left = (width - WIDTH) / 2;
        top = Math.max(4, (height - panelH) / 2);

        int y = top + 22;
        y = section(BUILD, current, design, y);
        y = section(BRUSHES, current, design, y);
        y = section(CLIPBOARD, current, design, y);
        options(held, current, y + 10);

        int by = top + panelH - BUTTON_H - 8;
        int third = (WIDTH - 16 - 2 * GAP) / 3;
        addRenderableWidget(Button.builder(Component.translatable(design ? "screen.glyphwright.menu.leave_design" : "screen.glyphwright.menu.design"), b -> {
            PacketDistributor.sendToServer(DesignTogglePayload.INSTANCE);
            onClose();
        }).bounds(left + 8, by, third, BUTTON_H).build());
        Button picker = addRenderableWidget(Button.builder(Component.translatable("screen.glyphwright.menu.picker"),
                b -> minecraft.setScreen(new BlockPickerScreen(held()))).bounds(left + 8 + third + GAP, by, third, BUTTON_H).build());
        picker.active = design;
        picker.setTooltip(Tooltip.create(Component.translatable("screen.glyphwright.menu.picker_tip")));
        addRenderableWidget(Button.builder(Component.translatable("screen.glyphwright.menu.board"),
                b -> minecraft.setScreen(new BoardScreen())).bounds(left + 8 + 2 * (third + GAP), by, third, BUTTON_H).build());
    }

    /** One row of mode buttons under a label. @return the y of the next section */
    private int section(List<ShapeMode> modes, ShapeMode current, boolean design, int y) {
        int x = left + 8;
        for (ShapeMode mode : modes) {
            boolean selected = mode == current;
            Component label = Component.translatable("menu.glyphwright.shape." + mode.getSerializedName());
            Button b = addRenderableWidget(Button.builder(
                            selected ? label.copy().withStyle(ChatFormatting.YELLOW, ChatFormatting.BOLD) : label,
                            btn -> pick(mode))
                    .bounds(x, y + 10, BUTTON_W, BUTTON_H)
                    .tooltip(Tooltip.create(Component.translatable("menu.glyphwright.tip." + mode.getSerializedName())))
                    .build());
            // Move picks up ghosts, and terrain brushes reshape the real world: each only makes sense on its side.
            if (mode == ShapeMode.MOVE && !design) b.active = false;
            if (mode.isTerrain() && design) b.active = false;
            x += BUTTON_W + GAP;
        }
        return y + SECTION_H;
    }

    /** The current mode's settings, as -/+ and toggle buttons. */
    private void options(ItemStack held, ShapeMode current, int y) {
        int x = left + 8;
        if (current.isBrush()) {
            x = stepper(x, y, ToolOptionPayload.ADJUST, Component.translatable("screen.glyphwright.menu.radius", GlyphToolItem.radius(held)));
        }
        if (current == ShapeMode.TERRAIN) {
            boolean lower = GlyphToolItem.terrainLower(held);
            addRenderableWidget(Button.builder(Component.translatable(lower ? "screen.glyphwright.menu.lower" : "screen.glyphwright.menu.raise"),
                    b -> send(ToolOptionPayload.MIRROR, 1)).bounds(x, y, 2 * BUTTON_W + GAP, BUTTON_H).build());
        }
        if (current == ShapeMode.PASTE || current == ShapeMode.ARRAY) {
            PasteSettings paste = GlyphToolItem.pasteSettings(held);
            x = stepper(x, y, ToolOptionPayload.ADJUST, Component.translatable("screen.glyphwright.menu.turn", paste.turns() * 90));
            addRenderableWidget(Button.builder(Component.translatable(paste.mirror() ? "screen.glyphwright.menu.mirror_on" : "screen.glyphwright.menu.mirror_off"),
                    b -> send(ToolOptionPayload.MIRROR, 1)).bounds(x, y, BUTTON_W, BUTTON_H).build());
            x += BUTTON_W + GAP;
            if (current == ShapeMode.ARRAY) {
                stepper(x, y, ToolOptionPayload.ADJUST_ALT, Component.translatable("screen.glyphwright.menu.count", paste.count()));
            }
        }
    }

    /** [-] value [+]. @return the x after it */
    private int stepper(int x, int y, int option, Component value) {
        addRenderableWidget(Button.builder(Component.literal("-"), b -> send(option, -1)).bounds(x, y, BUTTON_H, BUTTON_H).build());
        int labelW = BUTTON_W + 8;
        addRenderableWidget(Button.builder(value, b -> {}).bounds(x + BUTTON_H + 2, y, labelW, BUTTON_H).build()).active = false;
        addRenderableWidget(Button.builder(Component.literal("+"), b -> send(option, 1))
                .bounds(x + BUTTON_H + 4 + labelW, y, BUTTON_H, BUTTON_H).build());
        return x + 2 * BUTTON_H + labelW + 4 + GAP * 2;
    }

    private void pick(ShapeMode mode) {
        send(ToolOptionPayload.SET_SHAPE, mode.ordinal());
        onClose();
    }

    private static void send(int option, int step) {
        PacketDistributor.sendToServer(new ToolOptionPayload(option, step));
    }

    @Override
    public void tick() {
        Object now = snapshot(held());
        if (now == null) {
            onClose(); // tool put away
        } else if (!Objects.equals(now, shown)) {
            rebuildWidgets(); // the server applied a change: show the new values
        }
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (ModKeys.MENU.matches(key, scan)) {
            onClose();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        g.drawCenteredString(font, title, width / 2, top + 8, 0xFFFFFF);
        int y = top + 22;
        for (String key : new String[] {"build", "brushes", "clipboard", "options"}) {
            g.drawString(font, Component.translatable("screen.glyphwright.menu." + key), left + 8, y, 0xA0A0A0);
            y += SECTION_H;
        }
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(g, mouseX, mouseY, partialTick);
        g.fill(left, top, left + WIDTH, top + panelH, 0xC0101018);
        g.renderOutline(left, top, WIDTH, panelH, 0xFF6A5ACD);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
