// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.registry;

import io.github.dvrkstvr.glyphwright.Glyphwright;
import io.github.dvrkstvr.glyphwright.blueprint.DesignState;
import java.util.function.Supplier;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/** Data attached to players. */
public final class ModAttachments {
    public static final DeferredRegister<AttachmentType<?>> REGISTER =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, Glyphwright.MOD_ID);

    /** Design mode on/off and where to return to. */
    public static final Supplier<AttachmentType<DesignState>> DESIGN = REGISTER.register("design",
            () -> AttachmentType.builder(() -> DesignState.NONE).serialize(DesignState.CODEC).build());

    private ModAttachments() {}
}
