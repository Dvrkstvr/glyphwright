// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.network;

import io.github.dvrkstvr.glyphwright.Glyphwright;
import io.github.dvrkstvr.glyphwright.blueprint.DesignMode;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Client → server: the Design mode key. */
public record DesignTogglePayload() implements CustomPacketPayload {
    public static final DesignTogglePayload INSTANCE = new DesignTogglePayload();
    public static final Type<DesignTogglePayload> TYPE = new Type<>(Glyphwright.id("design_toggle"));
    public static final StreamCodec<ByteBuf, DesignTogglePayload> STREAM_CODEC = StreamCodec.unit(INSTANCE);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(DesignTogglePayload payload, IPayloadContext ctx) {
        if (ctx.player() instanceof ServerPlayer player) DesignMode.toggle(player);
    }
}
