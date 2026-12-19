// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.client;

import io.github.dvrkstvr.glyphwright.blueprint.ClientTemplates;
import io.github.dvrkstvr.glyphwright.blueprint.TemplateStore;
import io.github.dvrkstvr.glyphwright.network.TemplateActionPayload;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The blueprint board: your saved templates. Save the glyph's clipboard under a name, load a template
 * onto the glyph (Paste mode; in Design mode it goes down as ghosts you can then Move around), delete
 * one, or import a structure file by id.
 */
public final class BoardScreen extends Screen {
    private static final int WIDTH = 260;
    private static final int ROWS = 8;
    private static final int ROW_H = 14;

    private EditBox nameBox;
    private EditBox importBox;
    private Button loadButton;
    private Button deleteButton;
    private int selected = -1;
    /** An action was sent; buttons wait for the server's updated list. */
    private boolean waiting;
    private int scroll;
    private int seenVersion = -1;
    private int left;
    private int top;

    public BoardScreen() {
        super(Component.translatable("screen.glyphwright.board"));
    }

    private int listTop() {
        return top + 22;
    }

    @Override
    protected void init() {
        left = (width - WIDTH) / 2;
        top = Math.max(4, (height - (ROWS * ROW_H + 120)) / 2);
        int y = listTop() + ROWS * ROW_H + 6;
        loadButton = addRenderableWidget(Button.builder(Component.translatable("screen.glyphwright.board.load"), b -> act(TemplateActionPayload.LOAD, true))
                .bounds(left + 8, y, 118, 18).build());
        deleteButton = addRenderableWidget(Button.builder(Component.translatable("screen.glyphwright.board.delete"), b -> act(TemplateActionPayload.DELETE, false))
                .bounds(left + WIDTH - 126, y, 118, 18).build());
        y += 26;
        nameBox = addRenderableWidget(new EditBox(font, left + 8, y, 160, 16, Component.translatable("screen.glyphwright.board.name")));
        nameBox.setMaxLength(TemplateStore.MAX_NAME);
        nameBox.setHint(Component.translatable("screen.glyphwright.board.name").withStyle(s -> s.withColor(0x808080)));
        addRenderableWidget(Button.builder(Component.translatable("screen.glyphwright.board.save"), b -> {
            PacketDistributor.sendToServer(new TemplateActionPayload(TemplateActionPayload.SAVE, 0, nameBox.getValue()));
            nameBox.setValue("");
            waiting = true;
            updateButtons();
        }).bounds(left + 172, y - 1, WIDTH - 180, 18).build());
        y += 24;
        importBox = addRenderableWidget(new EditBox(font, left + 8, y, 160, 16, Component.translatable("screen.glyphwright.board.import_id")));
        importBox.setMaxLength(200);
        importBox.setHint(Component.translatable("screen.glyphwright.board.import_id").withStyle(s -> s.withColor(0x808080)));
        addRenderableWidget(Button.builder(Component.translatable("screen.glyphwright.board.import"), b -> {
            if (!importBox.getValue().isBlank()) {
                PacketDistributor.sendToServer(new TemplateActionPayload(TemplateActionPayload.IMPORT, 0, importBox.getValue()));
                waiting = true;
                updateButtons();
            }
        }).bounds(left + 172, y - 1, WIDTH - 180, 18).build());
        PacketDistributor.sendToServer(new TemplateActionPayload(TemplateActionPayload.LIST, 0, ""));
        updateButtons();
    }

    private void act(int action, boolean close) {
        if (waiting || selected < 0 || selected >= ClientTemplates.names().size()) return;
        PacketDistributor.sendToServer(new TemplateActionPayload(action, selected, ClientTemplates.names().get(selected)));
        waiting = true;
        if (action == TemplateActionPayload.DELETE) selected = -1;
        updateButtons();
        if (close) onClose();
    }

    private void updateButtons() {
        boolean has = !waiting && selected >= 0 && selected < ClientTemplates.names().size();
        loadButton.active = has;
        deleteButton.active = has;
    }

    @Override
    public void tick() {
        if (ClientTemplates.version() != seenVersion) {
            seenVersion = ClientTemplates.version();
            waiting = false;
            if (selected >= ClientTemplates.names().size()) selected = -1;
            scroll = Mth.clamp(scroll, 0, maxScroll());
            updateButtons();
        }
    }

    private int maxScroll() {
        return Math.max(0, ClientTemplates.names().size() - ROWS);
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float partialTick) {
        super.renderBackground(g, mx, my, partialTick);
        int h = ROWS * ROW_H + 120;
        g.fill(left - 1, top - 1, left + WIDTH + 1, top + h + 1, 0xFF6FD3FF);
        g.fill(left, top, left + WIDTH, top + h, 0xF0101820);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partialTick) {
        super.render(g, mx, my, partialTick);
        g.drawString(font, title, left + 8, top + 8, 0xFF9FE7FF, false);
        List<String> names = ClientTemplates.names();
        int y0 = listTop();
        g.fill(left + 8, y0, left + WIDTH - 8, y0 + ROWS * ROW_H, 0x30FFFFFF);
        if (names.isEmpty()) {
            g.drawString(font, Component.translatable("screen.glyphwright.board.empty"), left + 12, y0 + 4, 0xFF808890, false);
        }
        for (int row = 0; row < ROWS; row++) {
            int i = row + scroll;
            if (i >= names.size()) break;
            int y = y0 + row * ROW_H;
            boolean hover = mx >= left + 8 && mx < left + WIDTH - 8 && my >= y && my < y + ROW_H;
            if (i == selected) g.fill(left + 8, y, left + WIDTH - 8, y + ROW_H, 0x806FD3FF);
            else if (hover) g.fill(left + 8, y, left + WIDTH - 8, y + ROW_H, 0x40FFFFFF);
            g.drawString(font, names.get(i), left + 12, y + 3, 0xFFFFFFFF, false);
            Component size = Component.translatable("screen.glyphwright.board.blocks", ClientTemplates.size(i));
            g.drawString(font, size, left + WIDTH - 12 - font.width(size), y + 3, 0xFF9FA8B0, false);
        }
        Component status = ClientTemplates.status();
        if (!status.getString().isEmpty()) {
            g.drawString(font, status, left + WIDTH - 8 - Math.min(font.width(status), WIDTH - 90), top + 8, 0xFFFFFFFF, false);
        }
        int hintY = top + ROWS * ROW_H + 120 - 22;
        g.drawWordWrap(font, Component.translatable("screen.glyphwright.board.hint"), left + 8, hintY, WIDTH - 16, 0xFF808890);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        int y0 = listTop();
        if (button == 0 && mx >= left + 8 && mx < left + WIDTH - 8 && my >= y0 && my < y0 + ROWS * ROW_H) {
            int i = (int) ((my - y0) / ROW_H) + scroll;
            if (i < ClientTemplates.names().size()) {
                selected = i;
                updateButtons();
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double scrollX, double scrollY) {
        scroll = Mth.clamp(scroll - (int) Math.signum(scrollY), 0, maxScroll());
        return true;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
