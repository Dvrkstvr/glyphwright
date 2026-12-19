// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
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
        return plan(mode, level, hit, radius, max, fill, rules, false, state -> true);
    }

    /**
     * @param fill   for the terrain brush: the top layer to use instead of the ground's own (off-hand block), or null
     * @param lower  the terrain brush digs a hollow instead of raising a hill
     * @param usable which blocks the player can pay for; the terrain brush falls back to the next layer down
     */
    public static Shapes.Plan plan(ShapeMode mode, BlockGetter level, BlockPos hit, int radius, int max,
                                   @Nullable BlockState fill, EditRules rules, boolean lower, Predicate<BlockState> usable) {
        int r = Math.max(0, Math.min(radius, Shapes.MAX_BRUSH_RADIUS));
        Edits edits = new Edits(level, max);
        switch (mode) {
            case PAINT -> paint(edits, hit, r, fill, rules);
            case FLATTEN -> flatten(edits, hit, r, fill, rules);
            case SMOOTH -> smooth(edits, hit, r, fill, rules);
            case TERRAIN -> terrain(edits, hit, r, fill, rules, lower, usable);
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
            // A hill can grow up to 1.25 r above a surface that sits up to 2 r above the aimed block.
            case TERRAIN -> new BlockPos[] {hit.offset(-r, -4 * r - 10, -r), hit.offset(r, 4 * r, r)};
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

    /**
     * Raise or lower a hill that looks like Minecraft ground: a wobbly round outline, a soft cosine
     * slope with lumps on it, and the same layers as the ground under the aimed block (grass on dirt
     * on stone, sand on sandstone...). Shapes come from fixed noise over world x/z, so the preview
     * matches the build and the same spot always gives the same hill.
     */
    private static void terrain(Edits e, BlockPos hit, int r, @Nullable BlockState topOverride, EditRules rules,
                                boolean lower, Predicate<BlockState> usable) {
        int minY = hit.getY() - 2 * r, maxY = hit.getY() + 2 * r;
        Layers layers = Layers.of(e.level, hit, minY, maxY, topOverride, usable);
        double reach = r + 0.5;
        List<BlockPos> fills = new ArrayList<>();
        for (int dz = -r; dz <= r; dz++) {
            for (int dx = -r; dx <= r; dx++) {
                int x = hit.getX() + dx, z = hit.getZ() + dz;
                double edge = reach * (0.75 + 0.45 * noise(x / 6.0, z / 6.0, 1));
                double d = Math.sqrt(dx * dx + dz * dz);
                if (d >= edge) continue;
                double fall = (1 + Math.cos(Math.PI * d / edge)) / 2;
                double lumps = 0.7 + 0.6 * noise(x / 3.0, z / 3.0, 2);
                int h = (int) Math.round(r * fall * lumps);
                if (h <= 0) continue;
                int surf = soil(e.level, x, z, minY, maxY);
                if (surf == Integer.MIN_VALUE) continue;
                if (lower) {
                    // Trees standing on the dug ground go too, so nothing is left floating.
                    for (int y = maxY; y > surf; y--) {
                        BlockPos p = new BlockPos(x, y, z);
                        BlockState s = e.level.getBlockState(p);
                        if ((s.is(net.minecraft.tags.BlockTags.LEAVES) || s.is(net.minecraft.tags.BlockTags.LOGS))
                                && rules.canBreak(e.level, p, s)) e.remove(p);
                    }
                    int floor = surf - h;
                    for (int y = surf; y > floor; y--) {
                        BlockPos p = new BlockPos(x, y, z);
                        if (!rules.canBreak(e.level, p, e.level.getBlockState(p))) {
                            floor = y;
                            break;
                        }
                        e.remove(p);
                    }
                    // Re-grass the new floor, so a dug valley looks grown rather than cut.
                    BlockPos p = new BlockPos(x, floor, z);
                    BlockState below = e.level.getBlockState(p);
                    if (layers.top != null && below != layers.top && below == layers.sub && layers.sub != layers.deep
                            && rules.canBreak(e.level, p, below)) {
                        e.replace(p, layers.top);
                    }
                } else {
                    int top = surf + h;
                    for (int y = surf + 1; y <= top; y++) {
                        BlockPos p = new BlockPos(x, y, z);
                        if (!empty(e.level, p)) break;
                        BlockState state = layers.at(top - y);
                        if (state == null) continue; // nothing carried for this layer
                        fills.add(p);
                        e.layer(p, state);
                    }
                }
            }
        }
        fills.sort((a, b) -> Integer.compare(a.getY(), b.getY()));
        for (BlockPos p : fills) e.place(p);
    }

    /** The ground's layers under the aimed block, swapped for what the player can pay for. */
    private record Layers(@Nullable BlockState top, @Nullable BlockState sub, @Nullable BlockState deep) {
        /** The block {@code depth} below the hill's top: top, then three of sub, then deep. */
        @Nullable BlockState at(int depth) {
            return depth == 0 ? top : depth <= 3 ? sub : deep;
        }

        static Layers of(BlockGetter level, BlockPos hit, int minY, int maxY, @Nullable BlockState override,
                         Predicate<BlockState> usable) {
            BlockState top = null, sub = null, deep = null;
            int surf = soil(level, hit.getX(), hit.getZ(), minY, maxY);
            if (surf != Integer.MIN_VALUE) {
                top = natural(level.getBlockState(new BlockPos(hit.getX(), surf, hit.getZ())));
                for (int depth = 1; depth <= 12; depth++) {
                    BlockPos p = new BlockPos(hit.getX(), surf - depth, hit.getZ());
                    BlockState s = level.getBlockState(p);
                    if (!ground(level, p, s)) continue;
                    s = natural(s);
                    if (sub == null && depth <= 6 && s != top) sub = s;
                    else if (sub != null && s != sub && s != top) {
                        deep = s;
                        break;
                    }
                }
            }
            // An off-hand top layer must be a full block: no slab, torch or chest hills.
            if (override != null && override.isCollisionShapeFullBlock(level, hit)) top = natural(override);
            if (sub == null) sub = top;
            if (deep == null) deep = sub;
            // Survival pays with real blocks: use the next layer down when a layer isn't carried.
            BlockState d = pick(usable, deep, sub, top);
            BlockState s = pick(usable, sub, deep, top);
            BlockState t = pick(usable, top, sub, deep);
            return new Layers(t, s, d);
        }

        private static @Nullable BlockState pick(Predicate<BlockState> usable, @Nullable BlockState... options) {
            for (BlockState o : options) if (o != null && usable.test(o)) return o;
            return null;
        }

        /** The plain block, not a snowy or waterlogged copy, and only if it has an item to pay with. */
        private static @Nullable BlockState natural(BlockState s) {
            return s.getBlock().asItem() instanceof net.minecraft.world.item.BlockItem ? s.getBlock().defaultBlockState() : null;
        }
    }

    /** Smooth value noise in [0, 1] over world x/z; {@code salt} picks an independent pattern. */
    static double noise(double x, double z, int salt) {
        int x0 = (int) Math.floor(x), z0 = (int) Math.floor(z);
        double fx = x - x0, fz = z - z0;
        double u = fx * fx * (3 - 2 * fx), v = fz * fz * (3 - 2 * fz);
        double a = hash(x0, z0, salt), b = hash(x0 + 1, z0, salt);
        double c = hash(x0, z0 + 1, salt), d = hash(x0 + 1, z0 + 1, salt);
        return (a + (b - a) * u) + ((c + (d - c) * u) - (a + (b - a) * u)) * v;
    }

    private static double hash(int x, int z, int salt) {
        long h = x * 0x9E3779B97F4A7C15L ^ z * 0xC2B2AE3D27D4EB4FL ^ salt * 0x165667B19E3779F9L;
        h = (h ^ (h >>> 31)) * 0xBF58476D1CE4E5B9L;
        h ^= h >>> 29;
        return (h >>> 11) * 0x1.0p-53;
    }

    /** Like {@link #surface}, but looks through trees: leaves and logs are not the ground a hill grows from. */
    private static int soil(BlockGetter level, int x, int z, int minY, int maxY) {
        for (int y = maxY; y >= minY; y--) {
            BlockPos p = new BlockPos(x, y, z);
            BlockState s = level.getBlockState(p);
            if (ground(level, p, s) && !s.is(net.minecraft.tags.BlockTags.LEAVES) && !s.is(net.minecraft.tags.BlockTags.LOGS)) return y;
        }
        return Integer.MIN_VALUE;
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
        final Map<BlockPos, BlockState> layers = new HashMap<>();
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

        /** A swap to a block of its own, not the tool's block. */
        void replace(BlockPos p, BlockState state) {
            if (room()) {
                replace.add(p);
                layers.put(p, state);
            }
        }

        /** Which block a later {@link #place} at {@code p} uses. */
        void layer(BlockPos p, BlockState state) {
            layers.put(p, state);
        }

        Shapes.Plan toPlan() {
            return new Shapes.Plan(List.copyOf(place), List.copyOf(replace), List.copyOf(remove), Shapes.Problem.NONE,
                    layers.isEmpty() ? null : Map.copyOf(layers));
        }
    }
}
