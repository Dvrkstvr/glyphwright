// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.blueprint;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * Whether a player is in Design mode, and where they entered it (they return there on leaving).
 * Saved with the player so a crash or disconnect mid-design still puts them back. {@code hadFlight} /
 * {@code wasFlying} remember flight another mod (a ring, a jetpack) gave, to hand it back on exit.
 */
public record DesignState(boolean active, Vec3 entry, float yRot, float xRot, ResourceKey<Level> dimension,
                          boolean hadFlight, boolean wasFlying) {
    public static final DesignState NONE = new DesignState(false, Vec3.ZERO, 0, 0, Level.OVERWORLD, false, false);

    public static final Codec<DesignState> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.BOOL.fieldOf("active").forGetter(DesignState::active),
            Vec3.CODEC.fieldOf("entry").forGetter(DesignState::entry),
            Codec.FLOAT.fieldOf("y_rot").forGetter(DesignState::yRot),
            Codec.FLOAT.fieldOf("x_rot").forGetter(DesignState::xRot),
            ResourceKey.codec(Registries.DIMENSION).fieldOf("dimension").forGetter(DesignState::dimension),
            Codec.BOOL.optionalFieldOf("had_flight", false).forGetter(DesignState::hadFlight),
            Codec.BOOL.optionalFieldOf("was_flying", false).forGetter(DesignState::wasFlying)
    ).apply(i, DesignState::new));
}
