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

    /**
     * The result of planning a shape.
     * @param positions spots to fill, in build order (empty when {@code tooBig})
     * @param tooBig the shape needs more than the allowed number of blocks
     */
    public record Plan(List<BlockPos> positions, boolean tooBig) {
        static Plan over() {
            return new Plan(List.of(), true);
        }
    }

    /**
     * Every spot {@code mode} covers between corners {@code a} and {@code b} that passes {@code keep}.
     * If more than {@code max} spots pass, the plan is refused as too big rather than cut short,
     * so you never get half a floor.
     */
    public static Plan plan(ShapeMode mode, BlockPos a, BlockPos b, int max, Predicate<BlockPos> keep) {
        b = effectiveEnd(mode, a, b);
        int minX = Math.min(a.getX(), b.getX()), maxX = Math.max(a.getX(), b.getX());
        int minY = Math.min(a.getY(), b.getY()), maxY = Math.max(a.getY(), b.getY());
        int minZ = Math.min(a.getZ(), b.getZ()), maxZ = Math.max(a.getZ(), b.getZ());
        long spanX = maxX - minX + 1L, spanY = maxY - minY + 1L, spanZ = maxZ - minZ + 1L;
        long scan = switch (mode) {
            case LINE -> Math.max(spanX, Math.max(spanY, spanZ));
            case WALL -> Math.max(spanX, spanZ) * spanY;
            case FLOOR, FILL, BOX -> spanX * spanY * spanZ;
        };
        if (scan > MAX_SCAN_VOLUME) return Plan.over();

        List<BlockPos> out = new ArrayList<>();
        switch (mode) {
            case LINE -> {
                for (BlockPos p : line(a, b)) {
                    if (keep.test(p) && !add(out, p, max)) return Plan.over();
                }
            }
            case WALL -> {
                // Walk the ground line once, then stack each column bottom to top.
                List<BlockPos> ground = line(new BlockPos(a.getX(), 0, a.getZ()), new BlockPos(b.getX(), 0, b.getZ()));
                for (int y = minY; y <= maxY; y++) {
                    for (BlockPos g : ground) {
                        BlockPos p = new BlockPos(g.getX(), y, g.getZ());
                        if (keep.test(p) && !add(out, p, max)) return Plan.over();
                    }
                }
            }
            case FLOOR, FILL, BOX -> {
                boolean hollow = mode == ShapeMode.BOX;
                for (int y = minY; y <= maxY; y++) {
                    for (int z = minZ; z <= maxZ; z++) {
                        for (int x = minX; x <= maxX; x++) {
                            if (hollow && x != minX && x != maxX && y != minY && y != maxY && z != minZ && z != maxZ) {
                                continue;
                            }
                            BlockPos p = new BlockPos(x, y, z);
                            if (keep.test(p) && !add(out, p, max)) return Plan.over();
                        }
                    }
                }
            }
        }
        return new Plan(List.copyOf(out), false);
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
