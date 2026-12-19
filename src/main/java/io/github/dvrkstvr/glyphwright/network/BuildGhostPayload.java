// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.network;

import io.github.dvrkstvr.glyphwright.Glyphwright;
import io.github.dvrkstvr.glyphwright.blueprint.BlueprintBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Client → server: right-click on a ghost with a glyph (outside Design mode): build it. */
public record BuildGhostPayload(BlockPos pos) implements CustomPacketPayload {
    public static final Type<BuildGhostPayload> TYPE = new Type<>(Glyphwright.id("build_ghost"));
    public static final StreamCodec<ByteBuf, BuildGhostPayload> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, BuildGhostPayload::pos,
            BuildGhostPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(BuildGhostPayload payload, IPayloadContext ctx) {
        if (ctx.player() instanceof ServerPlayer player) BlueprintBuilder.build(player, payload.pos());
    }
}
