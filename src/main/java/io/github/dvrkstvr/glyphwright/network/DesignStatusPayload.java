// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.network;

import io.github.dvrkstvr.glyphwright.Glyphwright;
import io.github.dvrkstvr.glyphwright.blueprint.ClientBlueprint;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Server → player: Design mode turned on or off, where it started and how far you may fly. */
public record DesignStatusPayload(boolean active, double x, double y, double z, int maxDistance)
        implements CustomPacketPayload {
    public static final Type<DesignStatusPayload> TYPE = new Type<>(Glyphwright.id("design_status"));
    public static final StreamCodec<ByteBuf, DesignStatusPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, DesignStatusPayload::active,
            ByteBufCodecs.DOUBLE, DesignStatusPayload::x,
            ByteBufCodecs.DOUBLE, DesignStatusPayload::y,
            ByteBufCodecs.DOUBLE, DesignStatusPayload::z,
            ByteBufCodecs.VAR_INT, DesignStatusPayload::maxDistance,
            DesignStatusPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(DesignStatusPayload payload, IPayloadContext ctx) {
        ClientBlueprint.setDesign(payload.active(), new Vec3(payload.x(), payload.y(), payload.z()), payload.maxDistance());
    }
}
