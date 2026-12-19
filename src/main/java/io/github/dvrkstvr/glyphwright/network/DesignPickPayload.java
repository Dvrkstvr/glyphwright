// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.network;

import io.github.dvrkstvr.glyphwright.Glyphwright;
import io.github.dvrkstvr.glyphwright.blueprint.DesignMode;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Client → server: a block chosen in the block picker. */
public record DesignPickPayload(Block block) implements CustomPacketPayload {
    public static final Type<DesignPickPayload> TYPE = new Type<>(Glyphwright.id("design_pick"));
    public static final StreamCodec<RegistryFriendlyByteBuf, DesignPickPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.registry(Registries.BLOCK), DesignPickPayload::block,
            DesignPickPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(DesignPickPayload payload, IPayloadContext ctx) {
        if (ctx.player() instanceof ServerPlayer player) DesignMode.pick(player, payload.block());
    }
}
