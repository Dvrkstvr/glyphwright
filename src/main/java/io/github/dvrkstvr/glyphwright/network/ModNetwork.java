// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.network;

import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** All custom packets. Bump the version string whenever a payload's format changes. */
public final class ModNetwork {
    private static final String VERSION = "1";

    private ModNetwork() {}

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar(VERSION);
        registrar.playToServer(SetRadiusPayload.TYPE, SetRadiusPayload.STREAM_CODEC, SetRadiusPayload::handle);
        registrar.playToServer(CycleShapePayload.TYPE, CycleShapePayload.STREAM_CODEC, CycleShapePayload::handle);
    }
}
