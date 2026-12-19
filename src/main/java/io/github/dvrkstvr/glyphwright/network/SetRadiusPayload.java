// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.network;

import io.github.dvrkstvr.glyphwright.Glyphwright;
import io.github.dvrkstvr.glyphwright.GlyphwrightConfig;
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

/** Client → server: the radius keys grow or shrink the held tool's brush. {@code step} is +1 or -1. */
public record SetRadiusPayload(int step) implements CustomPacketPayload {
    public static final Type<SetRadiusPayload> TYPE = new Type<>(Glyphwright.id("set_radius"));
    public static final StreamCodec<ByteBuf, SetRadiusPayload> STREAM_CODEC =
            ByteBufCodecs.VAR_INT.map(SetRadiusPayload::new, SetRadiusPayload::step);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    /** Runs on the server thread. Only ever touches the sender's own main-hand tool. */
    public static void handle(SetRadiusPayload payload, IPayloadContext ctx) {
        if (!(ctx.player() instanceof ServerPlayer player)) return;
        ItemStack held = player.getMainHandItem();
        if (!(held.getItem() instanceof GlyphToolItem) || !GlyphToolItem.shape(held).isBrush()) return;
        int next = Mth.clamp(GlyphToolItem.radius(held) + Integer.signum(payload.step()),
                1, GlyphwrightConfig.BRUSH_MAX_RADIUS.get());
        held.set(ModDataComponents.BRUSH_RADIUS.get(), next);
        player.displayClientMessage(Component.translatable("message.glyphwright.radius", next), true);
    }
}
