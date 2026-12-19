// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.engine;

import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import java.util.Locale;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.StringRepresentable;

/** Which shape the tool draws between the start point and the block you aim at. */
public enum ShapeMode implements StringRepresentable {
    /** A straight 3D line. */
    LINE,
    /** A vertical wall along the ground line between the two corners, as tall as their height difference. */
    WALL,
    /** A flat rectangle at the start point's height. */
    FLOOR,
    /** The hollow shell of the box between the two corners (walls, floor and ceiling). */
    BOX,
    /** The solid box between the two corners. */
    FILL;

    private static final ShapeMode[] VALUES = values();

    public static final Codec<ShapeMode> CODEC = StringRepresentable.fromEnum(ShapeMode::values);
    public static final StreamCodec<ByteBuf, ShapeMode> STREAM_CODEC =
            ByteBufCodecs.idMapper(i -> VALUES[Math.floorMod(i, VALUES.length)], ShapeMode::ordinal);

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** The next (or previous, for negative steps) mode, wrapping around. */
    public ShapeMode cycle(int step) {
        return VALUES[Math.floorMod(ordinal() + step, VALUES.length)];
    }

    public Component displayName() {
        return Component.translatable("shape.glyphwright." + getSerializedName());
    }
}
