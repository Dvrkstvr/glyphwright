// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.gametest;

import io.github.dvrkstvr.glyphwright.Glyphwright;
import io.github.dvrkstvr.glyphwright.blueprint.Blueprint;
import io.github.dvrkstvr.glyphwright.blueprint.BlueprintBuilder;
import io.github.dvrkstvr.glyphwright.blueprint.DesignMode;
import io.github.dvrkstvr.glyphwright.engine.ShapeMode;
import io.github.dvrkstvr.glyphwright.engine.Shapes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Blueprint storage and the Design-mode rules that don't need a player. */
@GameTestHolder(Glyphwright.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BlueprintTests {
    private BlueprintTests() {}

    @GameTest(template = "empty")
    public static void saveAndLoad(GameTestHelper h) {
        Blueprint bp = new Blueprint();
        BlockState stair = Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.EAST);
        bp.set(new BlockPos(1, 2, 3), Blocks.STONE.defaultBlockState());
        bp.set(new BlockPos(-5, 70, 9), stair);
        bp.set(new BlockPos(4, 4, 4), Blocks.STONE.defaultBlockState());
        bp.set(new BlockPos(4, 4, 4), null);
        h.assertTrue(bp.size() == 2, "set(null) should remove, size " + bp.size());

        CompoundTag tag = bp.save();
        var blocks = h.getLevel().registryAccess().lookupOrThrow(Registries.BLOCK);
        Blueprint back = Blueprint.load(tag, blocks, 1000);
        h.assertTrue(back.size() == 2, "loaded size " + back.size());
        h.assertTrue(back.get(new BlockPos(-5, 70, 9)) == stair, "stair state lost: " + back.get(new BlockPos(-5, 70, 9)));
        h.assertTrue(back.materials().get(Blocks.STONE.asItem()) == 1, "materials wrong");
        h.assertTrue(Blueprint.load(tag, blocks, 1).size() == 1, "load should respect the ghost cap");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void designRules(GameTestHelper h) {
        h.assertTrue(DesignMode.designable(Blocks.STONE), "stone should be designable");
        h.assertTrue(DesignMode.designable(Blocks.OAK_STAIRS), "stairs should be designable");
        h.assertFalse(DesignMode.designable(Blocks.OAK_DOOR), "doors can't be ghosts yet");
        h.assertFalse(DesignMode.designable(Blocks.COMMAND_BLOCK), "command blocks must never be ghosts");
        h.assertFalse(DesignMode.designable(Blocks.FIRE), "fire has no item");

        Blueprint bp = new Blueprint();
        BlockPos air = h.absolutePos(new BlockPos(1, 2, 1));
        BlockPos solid = h.absolutePos(new BlockPos(2, 2, 1));
        // The 1x1x1 test template is walled in by barriers, so set both spots explicitly.
        h.setBlock(new BlockPos(1, 2, 1), Blocks.AIR);
        h.setBlock(new BlockPos(2, 2, 1), Blocks.STONE);
        h.assertTrue(DesignMode.free(h.getLevel(), bp, air), "air should take a ghost");
        h.assertFalse(DesignMode.free(h.getLevel(), bp, solid), "stone spot shouldn't take a ghost");
        bp.set(air, Blocks.STONE.defaultBlockState());
        h.assertFalse(DesignMode.free(h.getLevel(), bp, air), "a ghost spot shouldn't take another ghost");

        Shapes.Plan single = Shapes.plan(ShapeMode.SINGLE, new BlockPos(9, 9, 9), new BlockPos(1, 1, 1), 10, p -> true);
        h.assertTrue(single.positions().size() == 1 && single.positions().get(0).equals(new BlockPos(1, 1, 1)),
                "single should place only at the clicked spot: " + single.positions());
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void buildConnected(GameTestHelper h) {
        // A 3-long row of ghosts plus one far away; the middle spot is already built.
        Blueprint bp = new Blueprint();
        BlockPos a = h.absolutePos(new BlockPos(1, 3, 1));
        BlockPos b = a.east();
        BlockPos c = b.east();
        BlockPos far = a.above(5);
        for (BlockPos p : new BlockPos[] {a, b, c, far, a.north(), a.north().north()}) {
            h.getLevel().setBlockAndUpdate(p, Blocks.AIR.defaultBlockState());
        }
        bp.set(a, Blocks.STONE.defaultBlockState());
        bp.set(b, Blocks.STONE.defaultBlockState());
        bp.set(c, Blocks.STONE.defaultBlockState());
        bp.set(far, Blocks.STONE.defaultBlockState());
        var level = h.getLevel();
        h.assertTrue(BlueprintBuilder.connected(level, bp::get, a, 100).size() == 3, "row of 3 should join, far one not");
        h.assertTrue(BlueprintBuilder.connected(level, bp::get, a, 2).size() == 2, "limit not respected");

        level.setBlockAndUpdate(b, Blocks.STONE.defaultBlockState());
        h.assertFalse(BlueprintBuilder.unbuilt(level, b, Blocks.STONE.defaultBlockState()), "built ghost counted as unbuilt");
        // With the middle built, the ends no longer touch (no diagonal path either).
        h.assertTrue(BlueprintBuilder.connected(level, bp::get, a, 100).size() == 1, "built ghost should split the row");

        // Diagonal neighbours join.
        bp.set(a.north().above(), Blocks.STONE.defaultBlockState());
        h.getLevel().setBlockAndUpdate(a.north().above(), Blocks.AIR.defaultBlockState());
        h.assertTrue(BlueprintBuilder.connected(level, bp::get, a, 100).size() == 2, "diagonal ghost should join");
        h.succeed();
    }
}
