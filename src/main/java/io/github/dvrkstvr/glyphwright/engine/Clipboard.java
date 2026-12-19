// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.engine;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.AbstractCauldronBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.GameMasterBlock;
import net.minecraft.world.level.block.MultifaceBlock;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import org.jetbrains.annotations.Nullable;

/**
 * A copied region: block states relative to the first corner you clicked. Only blocks that
 * {@link #sanitize} accepts are kept, so pasting only ever needs items you can hold.
 *
 * @param palette distinct block states
 * @param data    four ints per block: x, y, z (relative to the copy origin), palette index
 */
public record Clipboard(List<BlockState> palette, List<Integer> data) {
    /** Hard ceiling on stored blocks, whatever the config says, so a crafted item can't stall the server. */
    public static final int HARD_MAX_BLOCKS = 16_384;

    /**
     * Properties a paste keeps: which way a block faces and how it's shaped. Everything else (crop age,
     * candle and snow counts, cauldron or composter levels, powered, lit, open, extended...) goes back
     * to its default, so a paste never makes something worth more than the one item it costs.
     */
    private static final Set<Property<?>> KEPT = Set.of(
            BlockStateProperties.FACING, BlockStateProperties.HORIZONTAL_FACING, BlockStateProperties.FACING_HOPPER,
            BlockStateProperties.VERTICAL_DIRECTION, BlockStateProperties.ORIENTATION,
            BlockStateProperties.AXIS, BlockStateProperties.HORIZONTAL_AXIS,
            BlockStateProperties.HALF, BlockStateProperties.SLAB_TYPE, BlockStateProperties.STAIRS_SHAPE,
            BlockStateProperties.RAIL_SHAPE, BlockStateProperties.RAIL_SHAPE_STRAIGHT,
            BlockStateProperties.ROTATION_16, BlockStateProperties.DOOR_HINGE, BlockStateProperties.ATTACH_FACE,
            BlockStateProperties.BELL_ATTACHMENT, BlockStateProperties.HANGING,
            BlockStateProperties.NORTH, BlockStateProperties.EAST, BlockStateProperties.SOUTH,
            BlockStateProperties.WEST, BlockStateProperties.UP, BlockStateProperties.DOWN,
            BlockStateProperties.NORTH_WALL, BlockStateProperties.EAST_WALL, BlockStateProperties.SOUTH_WALL,
            BlockStateProperties.WEST_WALL);

    /** Untrusted input (a crafted item) is cleaned the same way as a fresh copy; bad data becomes an empty clipboard. */
    public Clipboard {
        List<BlockState> cleanPalette = new ArrayList<>(palette.size());
        for (BlockState state : palette) {
            BlockState clean = sanitize(state);
            cleanPalette.add(clean == null ? Blocks.AIR.defaultBlockState() : clean);
        }
        boolean valid = data.size() % 4 == 0 && data.size() / 4 <= HARD_MAX_BLOCKS;
        for (int i = 3; valid && i < data.size(); i += 4) {
            int id = data.get(i);
            valid = id >= 0 && id < cleanPalette.size();
        }
        palette = valid ? List.copyOf(cleanPalette) : List.of();
        data = valid ? List.copyOf(data) : List.of();
    }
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

    /**
     * The state a paste would place for this block, or null if it can't be copied: air, fluids, blocks
     * without an item, two-part blocks (doors, beds, tall plants, which cost one item but are two blocks),
     * filled cauldrons and climbing faces (vines, lichen) whose worth depends on their state.
     * Waterlogging is dropped; facing and shape are kept; every other property is reset to its default.
     */
    public static @Nullable BlockState sanitize(BlockState state) {
        if (state.isAir() || itemFor(state) == null) return null;
        Block block = state.getBlock();
        if (state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF) || state.hasProperty(BlockStateProperties.BED_PART)) return null;
        if (block instanceof AbstractCauldronBlock && block != Blocks.CAULDRON) return null;
        if (block instanceof MultifaceBlock || block instanceof VineBlock) return null;
        if (block instanceof GameMasterBlock) return null; // command, structure and jigsaw blocks
        if (block == Blocks.STRUCTURE_VOID || block == Blocks.BARRIER || block == Blocks.LIGHT) return null;
        if (state.hasProperty(BlockStateProperties.WATERLOGGED)) state = state.setValue(BlockStateProperties.WATERLOGGED, false);
        if (!state.getFluidState().isEmpty()) return null;
        BlockState clean = block.defaultBlockState();
        for (Property<?> property : state.getProperties()) {
            if (KEPT.contains(property)) clean = copy(state, clean, property);
        }
        // A double slab is two slabs; paste one so it costs what it's worth.
        if (clean.hasProperty(BlockStateProperties.SLAB_TYPE) && clean.getValue(BlockStateProperties.SLAB_TYPE) == SlabType.DOUBLE) {
            clean = clean.setValue(BlockStateProperties.SLAB_TYPE, SlabType.BOTTOM);
        }
        return clean;
    }

    private static <T extends Comparable<T>> BlockState copy(BlockState from, BlockState to, Property<T> property) {
        return to.setValue(property, from.getValue(property));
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
            BlockState state = sanitize(level.getBlockState(p));
            if (state == null) continue;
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
        return new Clipboard(palette, data);
    }

    /** A clipboard of the given blocks, relative to {@code origin}. States are cleaned like a copy. */
    public static Clipboard of(Map<BlockPos, BlockState> blocks, BlockPos origin) {
        List<BlockState> palette = new ArrayList<>();
        Map<BlockState, Integer> index = new HashMap<>();
        List<Integer> data = new ArrayList<>(blocks.size() * 4);
        for (Map.Entry<BlockPos, BlockState> e : blocks.entrySet()) {
            BlockState state = sanitize(e.getValue());
            if (state == null) continue;
            int id = index.computeIfAbsent(state, s -> {
                palette.add(s);
                return palette.size() - 1;
            });
            data.add(e.getKey().getX() - origin.getX());
            data.add(e.getKey().getY() - origin.getY());
            data.add(e.getKey().getZ() - origin.getZ());
            data.add(id);
        }
        return new Clipboard(palette, data);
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
