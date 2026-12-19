// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.network;

import io.github.dvrkstvr.glyphwright.Glyphwright;
import io.github.dvrkstvr.glyphwright.blueprint.DesignMode;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Client → server: a click in Design mode. The client picks what you aimed at (ghosts included,
 * which the server can't ray-trace against); the server re-checks reach and everything else.
 *
 * @param action {@link #USE}, {@link #REMOVE}, {@link #PICK} or {@link #UNDO}
 * @param pos    the block or ghost aimed at
 * @param face   the face aimed at
 * @param hit    where on that block the ray hit, as an offset from its corner (0..1 per axis)
 */
public record DesignActionPayload(int action, BlockPos pos, Direction face, float hx, float hy, float hz)
        implements CustomPacketPayload {
    public static final int USE = 0;
    public static final int REMOVE = 1;
    public static final int PICK = 2;
    public static final int UNDO = 3;

    public static final Type<DesignActionPayload> TYPE = new Type<>(Glyphwright.id("design_action"));
    public static final StreamCodec<ByteBuf, DesignActionPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, DesignActionPayload::action,
            BlockPos.STREAM_CODEC, DesignActionPayload::pos,
            Direction.STREAM_CODEC, DesignActionPayload::face,
            ByteBufCodecs.FLOAT, DesignActionPayload::hx,
            ByteBufCodecs.FLOAT, DesignActionPayload::hy,
            ByteBufCodecs.FLOAT, DesignActionPayload::hz,
            DesignActionPayload::new);

    public static DesignActionPayload of(int action, BlockPos pos, Direction face, Vec3 location) {
        return new DesignActionPayload(action, pos, face, (float) (location.x - pos.getX()),
                (float) (location.y - pos.getY()), (float) (location.z - pos.getZ()));
    }

    /** The hit point in world space, clamped onto the block so a crafted packet can't point elsewhere. */
    public Vec3 location() {
        return new Vec3(pos.getX() + clamp(hx), pos.getY() + clamp(hy), pos.getZ() + clamp(hz));
    }

    private static double clamp(float v) {
        return Float.isFinite(v) ? Math.max(0, Math.min(1, v)) : 0.5;
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(DesignActionPayload payload, IPayloadContext ctx) {
        if (ctx.player() instanceof ServerPlayer player) DesignMode.handleAction(player, payload);
    }
}
