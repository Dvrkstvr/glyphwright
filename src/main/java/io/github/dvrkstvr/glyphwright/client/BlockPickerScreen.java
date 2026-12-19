// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.client;

import io.github.dvrkstvr.glyphwright.blueprint.DesignMode;
import io.github.dvrkstvr.glyphwright.network.DesignPickPayload;
import io.github.dvrkstvr.glyphwright.registry.ModDataComponents;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import org.lwjgl.glfw.GLFW;
import org.jetbrains.annotations.Nullable;

/** Choose any block for Design mode, creative-inventory style: type to search, click to pick. */
public final class BlockPickerScreen extends Screen {
    private static final int COLS = 12;
    private static final int ROWS = 7;
    private static final int SLOT = 18;
    private static final int PAD = 7;

    /** Every designable block item, built once per session (the registry doesn't change). */
    private static List<ItemStack> allBlocks;

    private final @Nullable Block current;
    private final ItemStack tool;
    private EditBox search;
    private List<ItemStack> shown = List.of();
    private int scrollRow;
    private int left;
    private int top;

    public BlockPickerScreen(ItemStack tool) {
        super(Component.translatable("screen.glyphwright.picker"));
        this.current = tool.get(ModDataComponents.DESIGN_BLOCK.get());
        this.tool = tool;
    }

    private static List<ItemStack> allBlocks() {
        if (allBlocks == null) {
            List<ItemStack> out = new ArrayList<>();
            for (Item item : BuiltInRegistries.ITEM) {
                if (item instanceof BlockItem block && DesignMode.designable(block.getBlock())) out.add(new ItemStack(item));
            }
            allBlocks = List.copyOf(out);
        }
        return allBlocks;
    }

    private int panelWidth() {
        return COLS * SLOT + PAD * 2;
    }

    private int panelHeight() {
        return ROWS * SLOT + PAD * 3 + 16 + 10;
    }

    @Override
    protected void init() {
        left = (width - panelWidth()) / 2;
        top = (height - panelHeight()) / 2;
        String previous = search == null ? "" : search.getValue();
        search = new EditBox(font, left + PAD, top + PAD + 10, COLS * SLOT, 14, Component.translatable("screen.glyphwright.picker.search"));
        search.setHint(Component.translatable("screen.glyphwright.picker.search").withStyle(s -> s.withColor(0x808080)));
        search.setValue(previous);
        search.setResponder(text -> refilter());
        addRenderableWidget(search);
        setInitialFocus(search);
        refilter();
    }

    private void refilter() {
        String query = search.getValue().trim().toLowerCase(Locale.ROOT);
        // Only blocks you carry (creative and the Ascended Glyph: everything).
        List<ItemStack> pool = new ArrayList<>();
        for (ItemStack stack : allBlocks()) {
            if (minecraft != null && minecraft.player != null && stack.getItem() instanceof BlockItem b
                    && DesignMode.carries(minecraft.player, tool, b.getBlock())) pool.add(stack);
        }
        if (query.isEmpty()) {
            shown = pool;
        } else {
            List<ItemStack> out = new ArrayList<>();
            for (ItemStack stack : pool) {
                String name = stack.getHoverName().getString().toLowerCase(Locale.ROOT);
                String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
                if (name.contains(query) || id.contains(query)) out.add(stack);
            }
            shown = out;
        }
        scrollRow = 0;
    }

    private int maxScroll() {
        return Math.max(0, (shown.size() + COLS - 1) / COLS - ROWS);
    }

    private int gridTop() {
        return top + PAD * 2 + 10 + 14;
    }

    /** Index into {@link #shown} under the mouse, or -1. */
    private int slotAt(double mx, double my) {
        int col = Mth.floor((mx - left - PAD) / SLOT);
        int row = Mth.floor((my - gridTop()) / SLOT);
        if (col < 0 || col >= COLS || row < 0 || row >= ROWS) return -1;
        int index = (row + scrollRow) * COLS + col;
        return index < shown.size() ? index : -1;
    }

    /** The panel goes in the background pass so the search box (a widget) draws on top of it. */
    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float partialTick) {
        super.renderBackground(g, mx, my, partialTick);
        int w = panelWidth(), h = panelHeight();
        g.fill(left - 1, top - 1, left + w + 1, top + h + 1, 0xFF6FD3FF);
        g.fill(left, top, left + w, top + h, 0xF0101820);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partialTick) {
        super.render(g, mx, my, partialTick);
        g.drawString(font, title, left + PAD, top + PAD - 1, 0xFF9FE7FF, false);

        int gy = gridTop();
        int hovered = slotAt(mx, my);
        for (int row = 0; row < ROWS; row++) {
            for (int col = 0; col < COLS; col++) {
                int index = (row + scrollRow) * COLS + col;
                int x = left + PAD + col * SLOT, y = gy + row * SLOT;
                g.fill(x, y, x + SLOT - 1, y + SLOT - 1, 0x40FFFFFF);
                if (index >= shown.size()) continue;
                ItemStack stack = shown.get(index);
                if (current != null && stack.getItem() instanceof BlockItem b && b.getBlock() == current) {
                    g.fill(x, y, x + SLOT - 1, y + SLOT - 1, 0x806FD3FF);
                }
                if (index == hovered) g.fill(x, y, x + SLOT - 1, y + SLOT - 1, 0x80FFFFFF);
                g.renderItem(stack, x + 1, y + 1);
            }
        }
        // Scrollbar.
        int max = maxScroll();
        if (max > 0) {
            int trackX = left + PAD + COLS * SLOT + 1;
            int trackH = ROWS * SLOT;
            int thumbH = Math.max(8, trackH * ROWS / (ROWS + max));
            int thumbY = gy + (trackH - thumbH) * scrollRow / max;
            g.fill(trackX, gy, trackX + 3, gy + trackH, 0x40FFFFFF);
            g.fill(trackX, thumbY, trackX + 3, thumbY + thumbH, 0xFF6FD3FF);
        }
        Component footer = shown.isEmpty()
                ? Component.translatable("screen.glyphwright.picker.none")
                : Component.translatable("screen.glyphwright.picker.count", shown.size());
        g.drawString(font, footer, left + PAD, gy + ROWS * SLOT + 4, 0xFF808890, false);
        if (hovered >= 0) g.renderTooltip(font, shown.get(hovered), mx, my);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        int index = slotAt(mx, my);
        if (index >= 0 && button == 0) {
            choose(shown.get(index));
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double scrollX, double scrollY) {
        scrollRow = Mth.clamp(scrollRow - (int) Math.signum(scrollY), 0, maxScroll());
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if ((key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) && !shown.isEmpty()) {
            choose(shown.get(0));
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }

    private void choose(ItemStack stack) {
        if (stack.getItem() instanceof BlockItem block) {
            net.neoforged.neoforge.network.PacketDistributor.sendToServer(new DesignPickPayload(block.getBlock()));
            if (minecraft != null && minecraft.player != null) {
                minecraft.player.playSound(SoundEvents.UI_BUTTON_CLICK.value(), 0.4f, 1.2f);
            }
        }
        onClose();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
