// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.engine;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;

/**
 * How the clipboard is pasted.
 * @param turns  quarter turns clockwise (0-3)
 * @param mirror flip left-right before turning
 * @param count  copies in an array (1 = a single paste)
 */
public record PasteSettings(int turns, boolean mirror, int count) {
    public static final int MAX_COUNT = 64;
    public static final PasteSettings DEFAULT = new PasteSettings(0, false, 2);

    /** Values from an item can be crafted; keep them in range. */
    public PasteSettings {
        turns = Math.floorMod(turns, 4);
        count = Math.max(1, Math.min(MAX_COUNT, count));
    }

    public static final Codec<PasteSettings> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.fieldOf("turns").forGetter(PasteSettings::turns),
            Codec.BOOL.fieldOf("mirror").forGetter(PasteSettings::mirror),
            Codec.INT.fieldOf("count").forGetter(PasteSettings::count)
    ).apply(i, PasteSettings::new));

    public static final StreamCodec<ByteBuf, PasteSettings> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, PasteSettings::turns,
            ByteBufCodecs.BOOL, PasteSettings::mirror,
            ByteBufCodecs.VAR_INT, PasteSettings::count,
            PasteSettings::new);

    public Rotation rotation() {
        return Rotation.values()[Math.floorMod(turns, 4)];
    }

    public Mirror mirroring() {
        return mirror ? Mirror.LEFT_RIGHT : Mirror.NONE;
    }

    public PasteSettings turn(int step) {
        return new PasteSettings(Math.floorMod(turns + step, 4), mirror, count);
    }

    public PasteSettings flip() {
        return new PasteSettings(turns, !mirror, count);
    }

    public PasteSettings withCount(int step) {
        return new PasteSettings(turns, mirror, Math.max(1, Math.min(MAX_COUNT, count + step)));
    }
}
