// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.engine;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import org.jetbrains.annotations.Nullable;

/**
 * A copied region: block states relative to the first corner you clicked. Air, fluids and blocks
 * without an item (fire, portals) are left out, so pasting only ever needs items you can hold.
 *
 * @param palette distinct block states
 * @param data    four ints per block: x, y, z (relative to the copy origin), palette index
 */
public record Clipboard(List<BlockState> palette, List<Integer> data) {
    public static final Codec<Clipboard> CODEC = RecordCodecBuilder.create(i -> i.group(
            BlockState.CODEC.listOf().fieldOf("palette").forGetter(Clipboard::palette),
            Codec.INT.listOf().fieldOf("data").forGetter(Clipboard::data)
    ).apply(i, Clipboard::new));

    public static final StreamCodec<ByteBuf, Clipboard> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.idMapper(Block.BLOCK_STATE_REGISTRY).apply(ByteBufCodecs.list()), Clipboard::palette,
            ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list()), Clipboard::data,
            Clipboard::new);

    /** A planned paste: what to place, or why it was refused. */
    public record PastePlan(List<Placement> placements, Shapes.Problem problem) {
        public boolean refused() {
            return problem != Shapes.Problem.NONE;
        }
    }

    /** One block of the clipboard after rotate / mirror / offset. */
    public record Entry(BlockPos pos, BlockState state) {}

    public int size() {
        return data.size() / 4;
    }

    /** The item a pasted block costs, or null if it has none (then it was never copied). */
    public static @Nullable Item itemFor(BlockState state) {
        Item item = state.getBlock().asItem();
        return item == Items.AIR ? null : item;
    }

    /** Whether a block is worth copying: something solid you could place from an item. */
    public static boolean copyable(BlockState state) {
        return !state.isAir() && state.getFluidState().isEmpty() && itemFor(state) != null;
    }

    /**
     * Read the box between {@code a} and {@code b}, relative to {@code a}.
     * @return null if more than {@code max} blocks would be copied
     */
    public static @Nullable Clipboard capture(BlockGetter level, BlockPos a, BlockPos b, int max) {
        BlockPos min = new BlockPos(Math.min(a.getX(), b.getX()), Math.min(a.getY(), b.getY()), Math.min(a.getZ(), b.getZ()));
        BlockPos maxPos = new BlockPos(Math.max(a.getX(), b.getX()), Math.max(a.getY(), b.getY()), Math.max(a.getZ(), b.getZ()));
        List<BlockState> palette = new ArrayList<>();
        Map<BlockState, Integer> index = new HashMap<>();
        List<Integer> data = new ArrayList<>();
        for (BlockPos p : BlockPos.betweenClosed(min, maxPos)) {
            BlockState state = level.getBlockState(p);
            if (!copyable(state)) continue;
            if (data.size() / 4 >= max) return null;
            int id = index.computeIfAbsent(state, s -> {
                palette.add(s);
                return palette.size() - 1;
            });
            data.add(p.getX() - a.getX());
            data.add(p.getY() - a.getY());
            data.add(p.getZ() - a.getZ());
            data.add(id);
        }
        return new Clipboard(List.copyOf(palette), List.copyOf(data));
    }

    /** Every block, rotated and mirrored around the copy origin, then moved so the origin lands on {@code at}. */
    public List<Entry> transformed(BlockPos at, Rotation rotation, Mirror mirror) {
        List<Entry> out = new ArrayList<>(size());
        for (int i = 0; i + 3 < data.size(); i += 4) {
            BlockPos rel = new BlockPos(data.get(i), data.get(i + 1), data.get(i + 2));
            BlockPos moved = StructureTemplate.transform(rel, mirror, rotation, BlockPos.ZERO).offset(at);
            BlockState state = palette.get(data.get(i + 3)).mirror(mirror).rotate(rotation);
            out.add(new Entry(moved, state));
        }
        return out;
    }

    /** Size of the transformed copy along each axis, for spacing array copies. */
    public BlockPos extent(Rotation rotation, Mirror mirror) {
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (Entry e : transformed(BlockPos.ZERO, rotation, mirror)) {
            minX = Math.min(minX, e.pos().getX());
            minY = Math.min(minY, e.pos().getY());
            minZ = Math.min(minZ, e.pos().getZ());
            maxX = Math.max(maxX, e.pos().getX());
            maxY = Math.max(maxY, e.pos().getY());
            maxZ = Math.max(maxZ, e.pos().getZ());
        }
        if (minX == Integer.MAX_VALUE) return BlockPos.ZERO;
        return new BlockPos(maxX - minX + 1, maxY - minY + 1, maxZ - minZ + 1);
    }

    /**
     * The paste (or array of {@code count} pastes, each shifted by {@code step}) as placements.
     * Spots that aren't empty are skipped: a paste never overwrites what's already there.
     */
    public Shapes.Problem plan(BlockPos at, Rotation rotation, Mirror mirror, int count, BlockPos step, int max,
                               Predicate<BlockPos> empty, List<Placement> out) {
        List<Entry> base = transformed(BlockPos.ZERO, rotation, mirror);
        // Bottom-up, so supported blocks (torches, carpets) go in after what holds them.
        base.sort((x, y) -> Integer.compare(x.pos().getY(), y.pos().getY()));
        for (int c = 0; c < count; c++) {
            BlockPos origin = at.offset(step.getX() * c, step.getY() * c, step.getZ() * c);
            for (Entry e : base) {
                BlockPos p = e.pos().offset(origin);
                if (!empty.test(p)) continue;
                Item item = itemFor(e.state());
                if (item == null) continue;
                if (out.size() >= max) {
                    out.clear();
                    return Shapes.Problem.TOO_MANY_BLOCKS;
                }
                out.add(new Placement(p, e.state(), item));
            }
        }
        return Shapes.Problem.NONE;
    }
}
