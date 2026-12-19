// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.engine;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * Brushes that reshape existing terrain: paint, flatten and smooth. They read the world (client or
 * server, through {@link BlockGetter}) and return which blocks to break, swap and fill, in the order
 * the engine should do it: breaks top-down, then swaps, then fills bottom-up.
 */
public final class TerrainBrushes {
    private TerrainBrushes() {}

    /**
     * @param hit   the block the player aims at
     * @param fill  the block used for swaps and fills, or null (then only breaks are planned)
     * @param rules what may be broken
     */
    public static Shapes.Plan plan(ShapeMode mode, BlockGetter level, BlockPos hit, int radius, int max,
                                   @Nullable BlockState fill, EditRules rules) {
        int r = Math.max(0, Math.min(radius, Shapes.MAX_BRUSH_RADIUS));
        Edits edits = new Edits(level, max);
        switch (mode) {
            case PAINT -> paint(edits, hit, r, fill, rules);
            case FLATTEN -> flatten(edits, hit, r, fill, rules);
            case SMOOTH -> smooth(edits, hit, r, fill, rules);
            default -> throw new IllegalArgumentException(mode + " is not a terrain brush");
        }
        return edits.over ? Shapes.Plan.refused(Shapes.Problem.TOO_MANY_BLOCKS) : edits.toPlan();
    }

    /** The bounding corners {min, max} of what a terrain brush may touch around {@code hit}. */
    public static BlockPos[] bounds(ShapeMode mode, BlockPos hit, int radius) {
        int r = Math.max(0, Math.min(radius, Shapes.MAX_BRUSH_RADIUS));
        return switch (mode) {
            case FLATTEN -> new BlockPos[] {hit.offset(-r, -r, -r), hit.offset(r, 2 * r, r)};
            // Smooth also reads one column of margin around the circle.
            case SMOOTH -> new BlockPos[] {hit.offset(-r - 1, -2 * r, -r - 1), hit.offset(r + 1, 2 * r, r + 1)};
            default -> new BlockPos[] {hit.offset(-r, -r, -r), hit.offset(r, r, r)};
        };
    }

    /** Swap every exposed surface block in the ball for {@code fill}. */
    private static void paint(Edits e, BlockPos hit, int r, @Nullable BlockState fill, EditRules rules) {
        if (fill == null) return;
        int limit = r * r + r;
        for (int dy = r; dy >= -r; dy--) {
            for (int dz = -r; dz <= r; dz++) {
                for (int dx = -r; dx <= r; dx++) {
                    if (dx * dx + dy * dy + dz * dz > limit) continue;
                    BlockPos p = hit.offset(dx, dy, dz);
                    BlockState state = e.level.getBlockState(p);
                    if (state == fill || !ground(e.level, p, state) || !rules.canBreak(e.level, p, state)
                            || !exposed(e.level, p)) continue;
                    e.replace(p);
                }
            }
        }
    }

    /** Level the ground at the aimed block's height: break everything above (up to 2r), fill gaps below (down to r). */
    private static void flatten(Edits e, BlockPos hit, int r, @Nullable BlockState fill, EditRules rules) {
        int limit = r * r + r;
        for (int dy = 2 * r; dy >= 1; dy--) {
            for (int dz = -r; dz <= r; dz++) {
                for (int dx = -r; dx <= r; dx++) {
                    if (dx * dx + dz * dz > limit) continue;
                    BlockPos p = hit.offset(dx, dy, dz);
                    if (rules.canBreak(e.level, p, e.level.getBlockState(p))) e.remove(p);
                }
            }
        }
        if (fill == null) return;
        // Fill each column from the plane down to the first solid block (at most r deep), so dips are
        // filled but caves underneath are left alone. Collected per column, then placed bottom-up.
        List<BlockPos> fills = new ArrayList<>();
        for (int dz = -r; dz <= r; dz++) {
            for (int dx = -r; dx <= r; dx++) {
                if (dx * dx + dz * dz > limit) continue;
                for (int dy = 0; dy >= -r; dy--) {
                    BlockPos p = hit.offset(dx, dy, dz);
                    if (!empty(e.level, p)) break;
                    fills.add(p);
                }
            }
        }
        fills.sort((a, b) -> Integer.compare(a.getY(), b.getY()));
        for (BlockPos p : fills) e.place(p);
    }

    /**
     * Soften the ground: find each column's surface height, average it with its neighbours twice
     * (a small blur), then cut columns that end up lower and fill columns that end up higher.
     */
    private static void smooth(Edits e, BlockPos hit, int r, @Nullable BlockState fill, EditRules rules) {
        int limit = r * r + r;
        int size = 2 * r + 3; // one column of margin each side, so edge columns have neighbours
        int off = r + 1;
        int minY = hit.getY() - 2 * r, maxY = hit.getY() + 2 * r;
        int[][] height = new int[size][size];
        for (int i = 0; i < size; i++) {
            for (int j = 0; j < size; j++) {
                height[i][j] = surface(e.level, hit.getX() + i - off, hit.getZ() + j - off, minY, maxY);
            }
        }
        int[][] smoothed = blur(blur(height));

        List<BlockPos> fills = new ArrayList<>();
        for (int dz = -r; dz <= r; dz++) {
            for (int dx = -r; dx <= r; dx++) {
                if (dx * dx + dz * dz > limit) continue;
                int old = height[dx + off][dz + off];
                int target = smoothed[dx + off][dz + off];
                if (old == Integer.MIN_VALUE || target == Integer.MIN_VALUE) continue;
                int x = hit.getX() + dx, z = hit.getZ() + dz;
                for (int y = old; y > target; y--) {
                    BlockPos p = new BlockPos(x, y, z);
                    if (rules.canBreak(e.level, p, e.level.getBlockState(p))) e.remove(p);
                }
                for (int y = old + 1; y <= target; y++) {
                    BlockPos p = new BlockPos(x, y, z);
                    if (empty(e.level, p)) fills.add(p);
                }
            }
        }
        if (fill == null) return;
        fills.sort((a, b) -> Integer.compare(a.getY(), b.getY()));
        for (BlockPos p : fills) e.place(p);
    }

    /** Highest solid block in the column between minY and maxY, or MIN_VALUE if there is none. */
    private static int surface(BlockGetter level, int x, int z, int minY, int maxY) {
        for (int y = maxY; y >= minY; y--) {
            BlockPos p = new BlockPos(x, y, z);
            if (ground(level, p, level.getBlockState(p))) return y;
        }
        return Integer.MIN_VALUE;
    }

    /** 3x3 average of the known heights; unknown columns stay unknown. */
    private static int[][] blur(int[][] h) {
        int n = h.length;
        int[][] out = new int[n][n];
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < n; j++) {
                if (h[i][j] == Integer.MIN_VALUE) {
                    out[i][j] = Integer.MIN_VALUE;
                    continue;
                }
                long sum = 0;
                int count = 0;
                for (int a = Math.max(0, i - 1); a <= Math.min(n - 1, i + 1); a++) {
                    for (int b = Math.max(0, j - 1); b <= Math.min(n - 1, j + 1); b++) {
                        if (h[a][b] == Integer.MIN_VALUE) continue;
                        sum += h[a][b];
                        count++;
                    }
                }
                out[i][j] = (int) Math.round((double) sum / count);
            }
        }
        return out;
    }

    /** Full, solid blocks count as ground; torches, flowers, rails, carpets and crops don't. */
    private static boolean ground(BlockGetter level, BlockPos p, BlockState state) {
        return state.isCollisionShapeFullBlock(level, p);
    }

    private static boolean empty(BlockGetter level, BlockPos p) {
        return !level.isOutsideBuildHeight(p) && level.getBlockState(p).canBeReplaced();
    }

    private static boolean exposed(BlockGetter level, BlockPos p) {
        for (Direction d : Direction.values()) {
            if (level.getBlockState(p.relative(d)).canBeReplaced()) return true;
        }
        return false;
    }

    /** Collects edits and stops counting once over the tool's limit. */
    private static final class Edits {
        final BlockGetter level;
        final int max;
        final List<BlockPos> place = new ArrayList<>();
        final List<BlockPos> replace = new ArrayList<>();
        final List<BlockPos> remove = new ArrayList<>();
        boolean over;

        Edits(BlockGetter level, int max) {
            this.level = level;
            this.max = max;
        }

        private boolean room() {
            if (place.size() + replace.size() + remove.size() >= max) over = true;
            return !over;
        }

        void place(BlockPos p) {
            if (room()) place.add(p);
        }

        void replace(BlockPos p) {
            if (room()) replace.add(p);
        }

        void remove(BlockPos p) {
            if (room()) remove.add(p);
        }

        Shapes.Plan toPlan() {
            return new Shapes.Plan(List.copyOf(place), List.copyOf(replace), List.copyOf(remove), Shapes.Problem.NONE);
        }
    }
}
