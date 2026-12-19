// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.network;

import io.github.dvrkstvr.glyphwright.Glyphwright;
import io.github.dvrkstvr.glyphwright.blueprint.ClientTemplates;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import java.util.List;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Server → player: their saved templates (names and block counts) for the board screen. */
public record TemplateListPayload(List<String> names, List<Integer> sizes, Component status) implements CustomPacketPayload {
    public static final Type<TemplateListPayload> TYPE = new Type<>(Glyphwright.id("template_list"));
    public static final StreamCodec<RegistryFriendlyByteBuf, TemplateListPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.stringUtf8(64).apply(ByteBufCodecs.list(128)), TemplateListPayload::names,
            ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list(128)), TemplateListPayload::sizes,
            ComponentSerialization.TRUSTED_STREAM_CODEC, TemplateListPayload::status,
            TemplateListPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(TemplateListPayload payload, IPayloadContext ctx) {
        ClientTemplates.set(payload.names(), payload.sizes(), payload.status());
    }
}
