// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.gametest;

import io.github.dvrkstvr.glyphwright.Glyphwright;
import io.github.dvrkstvr.glyphwright.engine.Clipboard;
import io.github.dvrkstvr.glyphwright.engine.Placement;
import io.github.dvrkstvr.glyphwright.engine.Shapes;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Copy, rotate, mirror and array maths on a real (empty) test level. */
@GameTestHolder(Glyphwright.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ClipboardTests {
    private ClipboardTests() {}

    /** Three stone in a row along +x, plus a north-facing stair on top of the first. */
    private static Clipboard sample(GameTestHelper h) {
        h.setBlock(new BlockPos(0, 1, 0), Blocks.STONE);
        h.setBlock(new BlockPos(1, 1, 0), Blocks.STONE);
        h.setBlock(new BlockPos(2, 1, 0), Blocks.STONE);
        h.setBlock(new BlockPos(0, 2, 0), Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.NORTH));
        h.setBlock(new BlockPos(1, 2, 0), Blocks.WATER); // Fluids are never copied.
        Clipboard clip = Clipboard.capture(h.getLevel(), h.absolutePos(new BlockPos(0, 1, 0)), h.absolutePos(new BlockPos(2, 2, 0)), 100);
        h.assertTrue(clip != null, "capture refused under the limit");
        return clip;
    }

    private static Set<BlockPos> positions(List<Clipboard.Entry> entries) {
        return entries.stream().map(Clipboard.Entry::pos).collect(Collectors.toSet());
    }

    @GameTest(template = "empty")
    public static void captureSkipsAirAndFluids(GameTestHelper h) {
        Clipboard clip = sample(h);
        h.assertTrue(clip.size() == 4, "expected 4 copied blocks, got " + clip.size());
        h.assertTrue(clip.palette().size() == 2, "expected stone + stair in the palette, got " + clip.palette().size());
        h.assertTrue(Clipboard.capture(h.getLevel(), h.absolutePos(new BlockPos(0, 1, 0)), h.absolutePos(new BlockPos(2, 2, 0)), 3) == null,
                "capture over the limit not refused");
        // Corners clicked in reverse still give positions relative to the first click.
        Clipboard reversed = Clipboard.capture(h.getLevel(), h.absolutePos(new BlockPos(2, 2, 0)), h.absolutePos(new BlockPos(0, 1, 0)), 100);
        h.assertTrue(positions(reversed.transformed(BlockPos.ZERO, Rotation.NONE, Mirror.NONE)).contains(new BlockPos(-2, -1, 0)),
                "reverse-corner copy should be relative to the first click");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void rotateAndMirror(GameTestHelper h) {
        Clipboard clip = sample(h);
        Set<BlockPos> straight = positions(clip.transformed(BlockPos.ZERO, Rotation.NONE, Mirror.NONE));
        h.assertTrue(straight.equals(Set.of(new BlockPos(0, 0, 0), new BlockPos(1, 0, 0), new BlockPos(2, 0, 0), new BlockPos(0, 1, 0))),
                "unrotated positions wrong: " + straight);

        List<Clipboard.Entry> turned = clip.transformed(BlockPos.ZERO, Rotation.CLOCKWISE_90, Mirror.NONE);
        Set<BlockPos> turnedPos = positions(turned);
        h.assertTrue(turnedPos.equals(Set.of(new BlockPos(0, 0, 0), new BlockPos(0, 0, 1), new BlockPos(0, 0, 2), new BlockPos(0, 1, 0))),
                "90° positions wrong: " + turnedPos);
        BlockState stair = turned.stream().filter(e -> e.pos().getY() == 1).findFirst().orElseThrow().state();
        h.assertTrue(stair.getValue(StairBlock.FACING) == Direction.EAST, "stair should face east after 90°, faces " + stair.getValue(StairBlock.FACING));
        h.assertTrue(clip.extent(Rotation.CLOCKWISE_90, Mirror.NONE).equals(new BlockPos(1, 2, 3)), "90° extent wrong");
        h.assertTrue(clip.extent(Rotation.NONE, Mirror.NONE).equals(new BlockPos(3, 2, 1)), "extent wrong");

        // Half a turn runs the row back along -x.
        Set<BlockPos> twice = positions(clip.transformed(BlockPos.ZERO, Rotation.CLOCKWISE_180, Mirror.NONE));
        h.assertTrue(twice.contains(new BlockPos(-2, 0, 0)), "180° should run along -x: " + twice);

        // The mirror flips z before turning: the row (all z=0) stays put, but the stair turns round.
        List<Clipboard.Entry> mirrored = clip.transformed(BlockPos.ZERO, Rotation.CLOCKWISE_90, Mirror.LEFT_RIGHT);
        h.assertTrue(positions(mirrored).equals(turnedPos), "mirrored positions wrong: " + positions(mirrored));
        BlockState flipped = mirrored.stream().filter(e -> e.pos().getY() == 1).findFirst().orElseThrow().state();
        h.assertTrue(flipped.getValue(StairBlock.FACING) == Direction.WEST, "mirrored stair should face west, faces " + flipped.getValue(StairBlock.FACING));
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void sanitizedStates(GameTestHelper h) {
        h.assertTrue(Clipboard.sanitize(Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE, 7)).getValue(CropBlock.AGE) == 0,
                "crop age should reset");
        h.assertTrue(Clipboard.sanitize(Blocks.OAK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.DOUBLE))
                .getValue(SlabBlock.TYPE) == SlabType.BOTTOM, "double slab should paste as one slab");
        h.assertTrue(Clipboard.sanitize(Blocks.LAVA_CAULDRON.defaultBlockState()) == null, "lava cauldron copied");
        h.assertTrue(Clipboard.sanitize(Blocks.OAK_DOOR.defaultBlockState()) == null, "door copied");
        h.assertTrue(Clipboard.sanitize(Blocks.WATER.defaultBlockState()) == null, "water copied");
        BlockState wetStair = Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.WEST)
                .setValue(StairBlock.WATERLOGGED, true);
        BlockState dryStair = Clipboard.sanitize(wetStair);
        h.assertTrue(dryStair != null && !dryStair.getValue(StairBlock.WATERLOGGED)
                && dryStair.getValue(StairBlock.FACING) == Direction.WEST, "waterlogged stair should copy dry, same facing");
        // Crafted data: an out-of-range palette index empties the clipboard instead of crashing.
        Clipboard bad = new Clipboard(List.of(Blocks.STONE.defaultBlockState()), List.of(0, 0, 0, 5));
        h.assertTrue(bad.size() == 0, "bad palette index accepted");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void arrayPlan(GameTestHelper h) {
        Clipboard clip = sample(h);
        BlockPos step = new BlockPos(3, 0, 0);
        List<Placement> out = new ArrayList<>();
        Shapes.Problem ok = clip.plan(BlockPos.ZERO, Rotation.NONE, Mirror.NONE, 3, step, 100, p -> true, out);
        h.assertTrue(ok == Shapes.Problem.NONE && out.size() == 12, "3 copies of 4 should be 12, got " + out.size());
        h.assertTrue(out.stream().map(Placement::pos).distinct().count() == 12, "array copies overlap");
        for (int i = 1; i < out.size(); i++) {
            // Bottom-up within each copy: never a y=1 block before a y=0 block of the same copy.
            if (out.get(i).pos().getX() / 3 == out.get(i - 1).pos().getX() / 3) {
                h.assertTrue(out.get(i).pos().getY() >= out.get(i - 1).pos().getY(), "placements not bottom-up");
            }
        }

        out.clear();
        BlockPos taken = new BlockPos(4, 0, 0);
        clip.plan(BlockPos.ZERO, Rotation.NONE, Mirror.NONE, 3, step, 100, p -> !p.equals(taken), out);
        h.assertTrue(out.size() == 11, "an occupied spot should be skipped, got " + out.size());

        out.clear();
        Shapes.Problem tooMany = clip.plan(BlockPos.ZERO, Rotation.NONE, Mirror.NONE, 3, step, 11, p -> true, out);
        h.assertTrue(tooMany == Shapes.Problem.TOO_MANY_BLOCKS && out.isEmpty(), "12 blocks under an 11 limit: " + tooMany);
        h.succeed();
    }
}
