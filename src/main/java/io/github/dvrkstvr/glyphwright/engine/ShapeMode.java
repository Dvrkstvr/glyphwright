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
    /** One block at the spot you click, no start point needed. */
    SINGLE,
    /** A straight 3D line. */
    LINE,
    /** A vertical wall along the ground line between the two corners, as tall as their height difference. */
    WALL,
    /** A flat rectangle at the start point's height. */
    FLOOR,
    /** The hollow shell of the box between the two corners (walls, floor and ceiling). */
    BOX,
    /** The solid box between the two corners. */
    FILL,
    /** Brush: a solid ball resting against the surface you aim at, up to brush range away. */
    BALL,
    /** Brush: the top half of a ball, sitting on the spot you aim at. */
    DOME,
    /** Terrain brush: swap the exposed surface blocks in a ball for your block. */
    PAINT,
    /** Terrain brush: level the ground to the height of the block you aim at (cut above, fill below). */
    FLATTEN,
    /** Terrain brush: soften bumps and pits by averaging the ground height around each column. */
    SMOOTH,
    /** Terrain brush: raise (or lower) a natural-looking hill, layered like the ground it grows from. */
    TERRAIN,
    /** Click two corners to copy the blocks between them into the tool's clipboard (free). */
    COPY,
    /** Click a block to paste the clipboard there, turned and mirrored as set. */
    PASTE,
    /** Like paste, but several copies in a row in the direction you face. */
    ARRAY,
    /** Design mode: pick up a ghost structure (everything joined to the ghost you click) to place it elsewhere. */
    MOVE;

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

    /** Brushes act in one click at the spot you aim at (far away too); the rest use a start point. */
    public boolean isBrush() {
        return this == BALL || this == DOME || isTerrain();
    }

    /** Copy, paste and array work with the clipboard instead of a single block. */
    public boolean isClipboard() {
        return this == COPY || this == PASTE || this == ARRAY;
    }

    /** Needs two clicks: a start point, then the far corner. */
    public boolean usesAnchor() {
        return this == LINE || this == WALL || this == FLOOR || this == BOX || this == FILL || this == COPY;
    }

    /** Terrain brushes also break or swap existing blocks, not just fill empty space. */
    public boolean isTerrain() {
        return this == PAINT || this == FLATTEN || this == SMOOTH || this == TERRAIN;
    }

    public Component displayName() {
        return Component.translatable("shape.glyphwright." + getSerializedName());
    }
}
