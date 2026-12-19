// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.network;

import io.github.dvrkstvr.glyphwright.Glyphwright;
import io.github.dvrkstvr.glyphwright.blueprint.DesignMode;
import io.github.dvrkstvr.glyphwright.engine.ShapeMode;
import io.github.dvrkstvr.glyphwright.registry.ModDataComponents;
import io.github.dvrkstvr.glyphwright.tool.GlyphToolItem;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Client → server: sneak + scroll on a tool switches its shape. {@code step} is +1 or -1. */
public record CycleShapePayload(int step) implements CustomPacketPayload {
    public static final Type<CycleShapePayload> TYPE = new Type<>(Glyphwright.id("cycle_shape"));
    public static final StreamCodec<ByteBuf, CycleShapePayload> STREAM_CODEC =
            ByteBufCodecs.VAR_INT.map(CycleShapePayload::new, CycleShapePayload::step);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    /** Runs on the server thread. Only ever touches the sender's own main-hand tool. */
    public static void handle(CycleShapePayload payload, IPayloadContext ctx) {
        if (!(ctx.player() instanceof ServerPlayer player)) return;
        ItemStack held = player.getMainHandItem();
        if (!(held.getItem() instanceof GlyphToolItem)) return;
        ShapeMode previous = GlyphToolItem.shape(held);
        int step = Integer.signum(payload.step()) == 0 ? 1 : Integer.signum(payload.step());
        ShapeMode next = previous.cycle(step);
        // Move only works on ghosts, so outside Design mode the cycle skips it.
        if (next == ShapeMode.MOVE && !DesignMode.isActive(player)) next = next.cycle(step);
        setShape(player, held, next);
    }

    /** Switch the tool to {@code next} (from the scroll or the tool menu). */
    public static void setShape(ServerPlayer player, ItemStack held, ShapeMode next) {
        ShapeMode previous = GlyphToolItem.shape(held);
        if (next == ShapeMode.MOVE && !DesignMode.isActive(player)) return;
        held.set(ModDataComponents.SHAPE.get(), next);
        // Brushes and pastes don't use a start point, and a copy corner is the clicked block while a build
        // corner is the spot in front of it: drop the old one so it can't linger or be reused wrongly.
        if (!next.usesAnchor() || next.isClipboard() || previous.isClipboard()) held.remove(ModDataComponents.ANCHOR.get());
        player.displayClientMessage(Component.translatable("message.glyphwright.shape", next.displayName()), true);
    }
}
