// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.network;

import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** All custom packets. Bump the version string whenever a payload's format changes. */
public final class ModNetwork {
    private static final String VERSION = "5";

    private ModNetwork() {}

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar(VERSION);
        registrar.playToServer(ToolOptionPayload.TYPE, ToolOptionPayload.STREAM_CODEC, ToolOptionPayload::handle);
        registrar.playToServer(CycleShapePayload.TYPE, CycleShapePayload.STREAM_CODEC, CycleShapePayload::handle);
        registrar.playToServer(DesignTogglePayload.TYPE, DesignTogglePayload.STREAM_CODEC, DesignTogglePayload::handle);
        registrar.playToServer(DesignActionPayload.TYPE, DesignActionPayload.STREAM_CODEC, DesignActionPayload::handle);
        registrar.playToServer(DesignPickPayload.TYPE, DesignPickPayload.STREAM_CODEC, DesignPickPayload::handle);
        registrar.playToServer(BuildGhostPayload.TYPE, BuildGhostPayload.STREAM_CODEC, BuildGhostPayload::handle);
        registrar.playToServer(TemplateActionPayload.TYPE, TemplateActionPayload.STREAM_CODEC, TemplateActionPayload::handle);
        registrar.playToClient(TemplateListPayload.TYPE, TemplateListPayload.STREAM_CODEC, TemplateListPayload::handle);
        registrar.playToClient(BlueprintSyncPayload.TYPE, BlueprintSyncPayload.STREAM_CODEC, BlueprintSyncPayload::handle);
        registrar.playToClient(DesignStatusPayload.TYPE, DesignStatusPayload.STREAM_CODEC, DesignStatusPayload::handle);
    }
}
