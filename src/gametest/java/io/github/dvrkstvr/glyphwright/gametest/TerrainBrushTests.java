// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.gametest;

import io.github.dvrkstvr.glyphwright.Glyphwright;
import io.github.dvrkstvr.glyphwright.engine.EditRules;
import io.github.dvrkstvr.glyphwright.engine.ShapeMode;
import io.github.dvrkstvr.glyphwright.engine.Shapes;
import io.github.dvrkstvr.glyphwright.engine.TerrainBrushes;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Tiers;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Terrain brushes against real blocks in the test world. Each test has its own batch so their 13x13 grounds never overlap. */
@GameTestHolder(Glyphwright.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TerrainBrushTests {
    private static final EditRules STONE_TIER = new EditRules(Tiers.STONE, EditRules.Drops.WORLD);
    private static final BlockState STONE = Blocks.STONE.defaultBlockState();
    private static final BlockState AIR = Blocks.AIR.defaultBlockState();

    private TerrainBrushTests() {}

    /** A 9x9 stone floor at y=0 (relative), air above, centred on the returned absolute position. */
    private static BlockPos ground(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos c = h.absolutePos(new BlockPos(0, 10, 0));
        for (int dx = -6; dx <= 6; dx++) {
            for (int dz = -6; dz <= 6; dz++) {
                for (int dy = -4; dy <= 8; dy++) {
                    level.setBlockAndUpdate(c.offset(dx, dy, dz), dy <= 0 ? STONE : AIR);
                }
            }
        }
        return c;
    }

    @GameTest(template = "empty", batch = "terrain_flatten")
    public static void flattenCutsBumpsAndFillsPits(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos c = ground(h);
        level.setBlockAndUpdate(c.offset(1, 1, 0), STONE);
        level.setBlockAndUpdate(c.offset(1, 2, 0), STONE);
        level.setBlockAndUpdate(c.offset(-1, 0, 1), AIR);
        level.setBlockAndUpdate(c.offset(9, 1, 0), STONE); // outside radius: untouched

        Shapes.Plan plan = TerrainBrushes.plan(ShapeMode.FLATTEN, level, c, 2, 1000, STONE, STONE_TIER);
        h.assertFalse(plan.refused(), "flatten refused: " + plan.problem());
        h.assertTrue(plan.remove().size() == 2, "expected the 2-block bump cut, got " + plan.remove());
        h.assertTrue(plan.remove().get(0).getY() > plan.remove().get(1).getY(), "breaks should go top-down");
        h.assertTrue(plan.positions().size() == 1 && plan.positions().get(0).equals(c.offset(-1, 0, 1)),
                "expected the pit filled, got " + plan.positions());
        h.succeed();
    }

    @GameTest(template = "empty", batch = "terrain_paint")
    public static void paintOnlyTouchesExposedBreakableBlocks(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos c = ground(h);
        level.setBlockAndUpdate(c.offset(0, 0, 1), Blocks.OBSIDIAN.defaultBlockState()); // stone tier can't harvest
        Shapes.Plan plan = TerrainBrushes.plan(ShapeMode.PAINT, level, c, 1, 1000,
                Blocks.DIRT.defaultBlockState(), STONE_TIER);
        h.assertFalse(plan.replace().isEmpty(), "paint found nothing to paint");
        h.assertTrue(plan.replace().stream().allMatch(p -> p.getY() == c.getY()), "paint touched buried blocks: " + plan.replace());
        h.assertFalse(plan.replace().contains(c.offset(0, 0, 1)), "paint swapped obsidian with a stone-tier tool");
        h.assertTrue(plan.remove().isEmpty() && plan.positions().isEmpty(), "paint should only swap");
        h.succeed();
    }

    @GameTest(template = "empty", batch = "terrain_smooth")
    public static void smoothLowersASpike(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos c = ground(h);
        for (int y = 1; y <= 4; y++) level.setBlockAndUpdate(c.offset(0, y, 0), STONE);
        Shapes.Plan plan = TerrainBrushes.plan(ShapeMode.SMOOTH, level, c, 2, 1000, STONE, STONE_TIER);
        h.assertTrue(plan.remove().contains(c.offset(0, 4, 0)), "smooth kept the spike top: " + plan.remove());
        h.assertTrue(plan.positions().stream().noneMatch(p -> p.getY() > c.getY() + 4), "smooth built above the spike");
        h.succeed();
    }

    @GameTest(template = "empty", batch = "terrain_limit")
    public static void terrainLimitRefuses(GameTestHelper h) {
        BlockPos c = ground(h);
        Shapes.Plan plan = TerrainBrushes.plan(ShapeMode.PAINT, h.getLevel(), c, 3, 5, Blocks.DIRT.defaultBlockState(), STONE_TIER);
        h.assertTrue(plan.problem() == Shapes.Problem.TOO_MANY_BLOCKS, "expected refusal, got " + plan.problem());
        h.succeed();
    }

    /** Grass on three dirt on stone, like vanilla ground. */
    private static BlockPos layeredGround(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos c = ground(h);
        for (int dx = -6; dx <= 6; dx++) {
            for (int dz = -6; dz <= 6; dz++) {
                level.setBlockAndUpdate(c.offset(dx, 0, dz), Blocks.GRASS_BLOCK.defaultBlockState());
                for (int dy = -3; dy <= -1; dy++) level.setBlockAndUpdate(c.offset(dx, dy, dz), Blocks.DIRT.defaultBlockState());
            }
        }
        return c;
    }

    @GameTest(template = "empty", batch = "terrain_raise")
    public static void terrainRaisesALayeredHill(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos c = layeredGround(h);
        Shapes.Plan plan = TerrainBrushes.plan(ShapeMode.TERRAIN, level, c, 4, 10_000, null, STONE_TIER, false, s -> true);
        h.assertFalse(plan.refused(), "terrain refused: " + plan.problem());
        h.assertFalse(plan.positions().isEmpty(), "terrain raised nothing");
        h.assertTrue(plan.layers() != null && plan.layers().keySet().containsAll(plan.positions()), "every fill needs a layer");
        h.assertTrue(plan.remove().isEmpty(), "raising should not break anything");
        // The tallest column's top is grass and the block under it is dirt.
        BlockPos peak = plan.positions().stream().max(java.util.Comparator.comparingInt(BlockPos::getY)).orElseThrow();
        h.assertTrue(plan.layers().get(peak).is(Blocks.GRASS_BLOCK), "hill top should be grass, got " + plan.layers().get(peak));
        if (peak.getY() > c.getY() + 1) {
            h.assertTrue(plan.layers().get(peak.below()).is(Blocks.DIRT), "under the top should be dirt");
        }
        for (int i = 1; i < plan.positions().size(); i++) {
            h.assertTrue(plan.positions().get(i - 1).getY() <= plan.positions().get(i).getY(), "fills should go bottom-up");
        }
        // Survival without grass: the top falls back to dirt.
        Shapes.Plan dirtOnly = TerrainBrushes.plan(ShapeMode.TERRAIN, level, c, 4, 10_000, null, STONE_TIER, false,
                s -> s.is(Blocks.DIRT));
        h.assertTrue(dirtOnly.layers() != null && dirtOnly.layers().values().stream().allMatch(s -> s.is(Blocks.DIRT)),
                "without grass or stone every layer should be dirt");
        h.succeed();
    }

    @GameTest(template = "empty", batch = "terrain_dig")
    public static void terrainDigsAndRegrasses(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos c = layeredGround(h);
        Shapes.Plan plan = TerrainBrushes.plan(ShapeMode.TERRAIN, level, c, 3, 10_000, null, STONE_TIER, true, s -> true);
        h.assertFalse(plan.refused(), "dig refused: " + plan.problem());
        h.assertTrue(plan.remove().contains(c), "dig should cut the aimed block");
        h.assertTrue(plan.positions().isEmpty(), "digging should not fill");
        h.assertTrue(plan.replace().stream().allMatch(p -> plan.layers().get(p).is(Blocks.GRASS_BLOCK)),
                "the new floor should be re-grassed");
        h.assertFalse(plan.replace().isEmpty(), "the dug floor got no grass");
        h.succeed();
    }
}
