// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.network;

import io.github.dvrkstvr.glyphwright.Glyphwright;
import io.github.dvrkstvr.glyphwright.blueprint.ClientBlueprint;
import io.netty.buffer.ByteBuf;
import java.util.List;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Server → owner: ghost changes for the owner's blueprint in their current dimension.
 *
 * @param full      replace everything the client has (login, dimension change) instead of patching
 * @param positions packed block positions
 * @param states    block state ids; 0 (air) removes the ghost
 */
public record BlueprintSyncPayload(boolean full, List<Long> positions, List<Integer> states) implements CustomPacketPayload {
    public static final Type<BlueprintSyncPayload> TYPE = new Type<>(Glyphwright.id("blueprint_sync"));
    public static final StreamCodec<ByteBuf, BlueprintSyncPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, BlueprintSyncPayload::full,
            ByteBufCodecs.VAR_LONG.apply(ByteBufCodecs.list()), BlueprintSyncPayload::positions,
            ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list()), BlueprintSyncPayload::states,
            BlueprintSyncPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(BlueprintSyncPayload payload, IPayloadContext ctx) {
        ClientBlueprint.apply(payload.full(), payload.positions(), payload.states());
    }
}
