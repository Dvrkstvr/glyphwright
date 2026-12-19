// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.network;

import io.github.dvrkstvr.glyphwright.Glyphwright;
import io.github.dvrkstvr.glyphwright.blueprint.Board;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Client → server: a blueprint board button.
 *
 * @param index which saved template (LOAD, DELETE)
 * @param name  template name (SAVE) or structure id (IMPORT)
 */
public record TemplateActionPayload(int action, int index, String name) implements CustomPacketPayload {
    public static final int LIST = 0;
    public static final int SAVE = 1;
    public static final int LOAD = 2;
    public static final int DELETE = 3;
    public static final int IMPORT = 4;

    public static final Type<TemplateActionPayload> TYPE = new Type<>(Glyphwright.id("template_action"));
    public static final StreamCodec<ByteBuf, TemplateActionPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, TemplateActionPayload::action,
            ByteBufCodecs.VAR_INT, TemplateActionPayload::index,
            ByteBufCodecs.stringUtf8(256), TemplateActionPayload::name,
            TemplateActionPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(TemplateActionPayload payload, IPayloadContext ctx) {
        if (ctx.player() instanceof ServerPlayer player) Board.handle(player, payload);
    }
}
