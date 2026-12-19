// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.network;

import io.github.dvrkstvr.glyphwright.Glyphwright;
import io.github.dvrkstvr.glyphwright.GlyphwrightConfig;
import io.github.dvrkstvr.glyphwright.engine.PasteSettings;
import io.github.dvrkstvr.glyphwright.engine.ShapeMode;
import io.github.dvrkstvr.glyphwright.registry.ModDataComponents;
import io.github.dvrkstvr.glyphwright.tool.GlyphToolItem;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Client → server: the tool option keys. What they change depends on the mode:
 * <ul>
 *   <li>{@link #ADJUST} ([ / ]): brush radius, or paste / array turn</li>
 *   <li>{@link #ADJUST_ALT} (sneak + [ / ]): array copy count</li>
 *   <li>{@link #MIRROR} (\): mirror the paste, or switch the terrain brush between raise and lower</li>
 *   <li>{@link #SET_SHAPE} (tool menu): switch to the shape whose ordinal is {@code step}</li>
 * </ul>
 */
public record ToolOptionPayload(int option, int step) implements CustomPacketPayload {
    public static final int ADJUST = 0;
    public static final int ADJUST_ALT = 1;
    public static final int MIRROR = 2;
    public static final int SET_SHAPE = 3;

    public static final Type<ToolOptionPayload> TYPE = new Type<>(Glyphwright.id("tool_option"));
    public static final StreamCodec<ByteBuf, ToolOptionPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, ToolOptionPayload::option,
            ByteBufCodecs.VAR_INT, ToolOptionPayload::step,
            ToolOptionPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    /** Runs on the server thread. Only ever touches the sender's own main-hand tool. */
    public static void handle(ToolOptionPayload payload, IPayloadContext ctx) {
        if (!(ctx.player() instanceof ServerPlayer player)) return;
        ItemStack held = player.getMainHandItem();
        if (!(held.getItem() instanceof GlyphToolItem)) return;
        if (payload.option() == SET_SHAPE) {
            ShapeMode[] all = ShapeMode.values();
            if (payload.step() >= 0 && payload.step() < all.length) CycleShapePayload.setShape(player, held, all[payload.step()]);
            return;
        }
        ShapeMode mode = GlyphToolItem.shape(held);
        int step = Integer.signum(payload.step());
        PasteSettings paste = GlyphToolItem.pasteSettings(held);
        Component message = null;

        if (mode.isBrush() && payload.option() == ADJUST) {
            int next = Mth.clamp(GlyphToolItem.radius(held) + step, 1, GlyphwrightConfig.BRUSH_MAX_RADIUS.get());
            held.set(ModDataComponents.BRUSH_RADIUS.get(), next);
            message = Component.translatable("message.glyphwright.radius", next);
        } else if ((mode == ShapeMode.PASTE || mode == ShapeMode.ARRAY) && payload.option() == ADJUST) {
            PasteSettings next = paste.turn(step);
            held.set(ModDataComponents.PASTE.get(), next);
            message = Component.translatable("message.glyphwright.turn", next.turns() * 90);
        } else if (mode == ShapeMode.ARRAY && payload.option() == ADJUST_ALT) {
            PasteSettings next = paste.withCount(step);
            held.set(ModDataComponents.PASTE.get(), next);
            message = Component.translatable("message.glyphwright.count", next.count());
        } else if ((mode == ShapeMode.PASTE || mode == ShapeMode.ARRAY) && payload.option() == MIRROR) {
            PasteSettings next = paste.flip();
            held.set(ModDataComponents.PASTE.get(), next);
            message = Component.translatable(next.mirror() ? "message.glyphwright.mirror_on" : "message.glyphwright.mirror_off");
        } else if (mode == ShapeMode.TERRAIN && payload.option() == MIRROR) {
            boolean lower = !GlyphToolItem.terrainLower(held);
            held.set(ModDataComponents.TERRAIN_LOWER.get(), lower);
            message = Component.translatable(lower ? "message.glyphwright.terrain_lower" : "message.glyphwright.terrain_raise");
        }
        if (message != null) player.displayClientMessage(message, true);
    }
}
