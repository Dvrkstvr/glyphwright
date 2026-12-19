// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.engine;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;

/**
 * Pure shape math, shared by the server (to build) and the client (to preview), so the
 * ghost you see is always exactly what gets placed.
 */
public final class Shapes {
    /**
     * Hard cap on how many spots a shape may even look at, whatever the tier allows. Keeps a start
     * point left far away from turning one click (or one preview frame) into millions of block reads.
     */
    public static final long MAX_SCAN_VOLUME = 1_000_000L;

    private Shapes() {}

    /** Why a plan was refused, if it was. */
    public enum Problem {
        NONE,
        /** More spots to fill than the tool may place in one action. */
        TOO_MANY_BLOCKS,
        /** The shape covers too much space to even check (start point left far away). */
        TOO_LARGE_AREA,
        /** Part of the shape is in chunks that aren't loaded. */
        NOT_LOADED
    }

    /**
     * The result of planning a shape or brush.
     * @param positions empty spots to fill, in build order (empty when refused)
     * @param replace   existing blocks to swap for the new block (terrain brushes)
     * @param remove    existing blocks to break, in break order (terrain brushes)
     * @param problem   why it was refused, or {@link Problem#NONE}
     * @param layers    the block for each fill and swap, when they differ (the terrain brush's grass, dirt and
     *                  stone layers); null means every fill and swap uses the tool's one block
     */
    public record Plan(List<BlockPos> positions, List<BlockPos> replace, List<BlockPos> remove, Problem problem,
                       @org.jetbrains.annotations.Nullable java.util.Map<BlockPos, net.minecraft.world.level.block.state.BlockState> layers) {
        public Plan(List<BlockPos> positions, List<BlockPos> replace, List<BlockPos> remove, Problem problem) {
            this(positions, replace, remove, problem, null);
        }

        public Plan(List<BlockPos> positions, Problem problem) {
            this(positions, List.of(), List.of(), problem);
        }

        public static Plan refused(Problem problem) {
            return new Plan(List.of(), problem);
        }

        public boolean refused() {
            return problem != Problem.NONE;
        }

        /** Blocks the build consumes (fills plus swaps). */
        public int blocksNeeded() {
            return positions.size() + replace.size();
        }

        /** Every change the build makes. */
        public int edits() {
            return positions.size() + replace.size() + remove.size();
        }
    }

    /** How many spots a tool may scan for one action: generous next to its block limit, never above the hard cap. */
    public static long scanLimit(int maxBlocks) {
        return Math.min(MAX_SCAN_VOLUME, Math.max(4096L, maxBlocks * 64L));
    }

    /** The block-aligned corners of the shape's bounding box, as {min, max}. */
    public static BlockPos[] bounds(ShapeMode mode, BlockPos a, BlockPos b) {
        if (mode == ShapeMode.SINGLE) a = b;
        b = effectiveEnd(mode, a, b);
        return new BlockPos[] {
                new BlockPos(Math.min(a.getX(), b.getX()), Math.min(a.getY(), b.getY()), Math.min(a.getZ(), b.getZ())),
                new BlockPos(Math.max(a.getX(), b.getX()), Math.max(a.getY(), b.getY()), Math.max(a.getZ(), b.getZ()))};
    }

    /**
     * Every spot {@code mode} covers between corners {@code a} and {@code b} that passes {@code keep}.
     * If more than {@code max} spots pass, the plan is refused as too big rather than cut short,
     * so you never get half a floor.
     */
    public static Plan plan(ShapeMode mode, BlockPos a, BlockPos b, int max, Predicate<BlockPos> keep) {
        if (mode == ShapeMode.SINGLE) a = b;
        b = effectiveEnd(mode, a, b);
        int minX = Math.min(a.getX(), b.getX()), maxX = Math.max(a.getX(), b.getX());
        int minY = Math.min(a.getY(), b.getY()), maxY = Math.max(a.getY(), b.getY());
        int minZ = Math.min(a.getZ(), b.getZ()), maxZ = Math.max(a.getZ(), b.getZ());
        long spanX = maxX - minX + 1L, spanY = maxY - minY + 1L, spanZ = maxZ - minZ + 1L;
        long scan = switch (mode) {
            case LINE, SINGLE -> Math.max(spanX, Math.max(spanY, spanZ));
            case WALL -> Math.max(spanX, spanZ) * spanY;
            case FLOOR, FILL -> spanX * spanY * spanZ;
            case BOX -> Math.min(spanX * spanY * spanZ, 2 * (spanX * spanY + spanY * spanZ + spanX * spanZ));
            case BALL, DOME, PAINT, FLATTEN, SMOOTH, TERRAIN, COPY, PASTE, ARRAY, MOVE -> throw new IllegalArgumentException("Brushes are planned separately");
        };
        if (scan > scanLimit(max)) return Plan.refused(Problem.TOO_LARGE_AREA);

        List<BlockPos> out = new ArrayList<>();
        switch (mode) {
            case LINE, SINGLE -> {
                for (BlockPos p : line(a, b)) {
                    if (keep.test(p) && !add(out, p, max)) return Plan.refused(Problem.TOO_MANY_BLOCKS);
                }
            }
            case WALL -> {
                // Walk the ground line once, then stack each column bottom to top.
                List<BlockPos> ground = line(new BlockPos(a.getX(), 0, a.getZ()), new BlockPos(b.getX(), 0, b.getZ()));
                for (int y = minY; y <= maxY; y++) {
                    for (BlockPos g : ground) {
                        BlockPos p = new BlockPos(g.getX(), y, g.getZ());
                        if (keep.test(p) && !add(out, p, max)) return Plan.refused(Problem.TOO_MANY_BLOCKS);
                    }
                }
            }
            case BALL, DOME, PAINT, FLATTEN, SMOOTH, TERRAIN, COPY, PASTE, ARRAY, MOVE -> throw new IllegalArgumentException("Brushes are planned separately");
            case FLOOR, FILL, BOX -> {
                boolean hollow = mode == ShapeMode.BOX;
                for (int y = minY; y <= maxY; y++) {
                    for (int z = minZ; z <= maxZ; z++) {
                        // Inside a hollow box, rows away from the top/bottom/front/back only touch the two side walls.
                        boolean innerRow = hollow && y != minY && y != maxY && z != minZ && z != maxZ;
                        int stepToFar = Math.max(1, maxX - minX);
                        for (int x = minX; x <= maxX; x += innerRow ? stepToFar : 1) {
                            BlockPos p = new BlockPos(x, y, z);
                            if (keep.test(p) && !add(out, p, max)) return Plan.refused(Problem.TOO_MANY_BLOCKS);
                        }
                    }
                }
            }
        }
        return new Plan(List.copyOf(out), Problem.NONE);
    }

    /** Most radius any brush may have, whatever the config says. */
    public static final int MAX_BRUSH_RADIUS = 32;

    /**
     * A brush shape around {@code center}: a ball, or a dome (the half at and above the centre).
     * Filled bottom to top so builds grow from the ground. Same too-big rule as {@link #plan}.
     */
    public static Plan brush(ShapeMode mode, BlockPos center, int radius, int max, Predicate<BlockPos> keep) {
        int r = Math.max(0, Math.min(radius, MAX_BRUSH_RADIUS));
        // r*r + r rounds the ball outward a little, so small balls look round instead of like a plus sign.
        int limit = r * r + r;
        int minDy = mode == ShapeMode.DOME ? 0 : -r;
        List<BlockPos> out = new ArrayList<>();
        for (int dy = minDy; dy <= r; dy++) {
            for (int dz = -r; dz <= r; dz++) {
                for (int dx = -r; dx <= r; dx++) {
                    if (dx * dx + dy * dy + dz * dz > limit) continue;
                    BlockPos p = center.offset(dx, dy, dz);
                    if (keep.test(p) && !add(out, p, max)) return Plan.refused(Problem.TOO_MANY_BLOCKS);
                }
            }
        }
        return new Plan(List.copyOf(out), Problem.NONE);
    }

    /** The bounding corners {min, max} of a brush around {@code center}. */
    public static BlockPos[] brushBounds(ShapeMode mode, BlockPos center, int radius) {
        if (mode.isTerrain()) return TerrainBrushes.bounds(mode, center, radius);
        int r = Math.max(0, Math.min(radius, MAX_BRUSH_RADIUS));
        return new BlockPos[] {center.offset(-r, mode == ShapeMode.DOME ? 0 : -r, -r), center.offset(r, r, r)};
    }

    /** The far corner the shape really uses: a floor stays at the start point's height. */
    public static BlockPos effectiveEnd(ShapeMode mode, BlockPos a, BlockPos b) {
        return mode == ShapeMode.FLOOR ? new BlockPos(b.getX(), a.getY(), b.getZ()) : b;
    }

    private static boolean add(List<BlockPos> out, BlockPos p, int max) {
        if (out.size() >= max) return false;
        out.add(p);
        return true;
    }

    /** A 3D line from {@code a} to {@code b} inclusive (Bresenham-style rounding, no duplicates). */
    public static List<BlockPos> line(BlockPos a, BlockPos b) {
        int dx = b.getX() - a.getX();
        int dy = b.getY() - a.getY();
        int dz = b.getZ() - a.getZ();
        int steps = Math.max(Math.abs(dx), Math.max(Math.abs(dy), Math.abs(dz)));
        Set<BlockPos> out = new LinkedHashSet<>();
        for (int i = 0; i <= steps; i++) {
            double t = steps == 0 ? 0 : (double) i / steps;
            out.add(new BlockPos(
                    a.getX() + (int) Math.round(dx * t),
                    a.getY() + (int) Math.round(dy * t),
                    a.getZ() + (int) Math.round(dz * t)));
        }
        return new ArrayList<>(out);
    }
}
