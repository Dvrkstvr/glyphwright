// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.gametest;

import io.github.dvrkstvr.glyphwright.Glyphwright;
import io.github.dvrkstvr.glyphwright.engine.ShapeMode;
import io.github.dvrkstvr.glyphwright.engine.Shapes;
import java.util.HashSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Pure shape math: block counts, no duplicates, and the too-big rules. */
@GameTestHolder(Glyphwright.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ShapeTests {
    private static final BlockPos O = BlockPos.ZERO;

    private ShapeTests() {}

    private static Shapes.Plan plan(ShapeMode mode, BlockPos b, int max) {
        return Shapes.plan(mode, O, b, max, p -> true);
    }

    private static void expect(GameTestHelper h, String what, Shapes.Plan plan, int count) {
        h.assertFalse(plan.refused(), what + " was refused: " + plan.problem());
        List<BlockPos> ps = plan.positions();
        h.assertTrue(ps.size() == count, what + ": expected " + count + " blocks, got " + ps.size());
        h.assertTrue(new HashSet<>(ps).size() == ps.size(), what + " has duplicate positions");
    }

    @GameTest(template = "empty")
    public static void twoCornerShapes(GameTestHelper h) {
        expect(h, "line 0..4", plan(ShapeMode.LINE, new BlockPos(4, 0, 0), 100), 5);
        expect(h, "diagonal line", plan(ShapeMode.LINE, new BlockPos(3, 3, 3), 100), 4);
        expect(h, "wall 5 wide 3 high", plan(ShapeMode.WALL, new BlockPos(4, 2, 0), 100), 15);
        expect(h, "floor 3x4 ignores end height", plan(ShapeMode.FLOOR, new BlockPos(2, 9, 3), 100), 12);
        expect(h, "solid box 3x3x3", plan(ShapeMode.FILL, new BlockPos(2, 2, 2), 100), 27);
        expect(h, "hollow box 3x3x3", plan(ShapeMode.BOX, new BlockPos(2, 2, 2), 100), 26);
        expect(h, "hollow box 5x5x5", plan(ShapeMode.BOX, new BlockPos(4, 4, 4), 1000), 125 - 27);
        expect(h, "hollow box 1 thick", plan(ShapeMode.BOX, new BlockPos(4, 0, 4), 100), 25);
        expect(h, "single block", plan(ShapeMode.FILL, O, 100), 1);
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void refusals(GameTestHelper h) {
        Shapes.Plan tooMany = plan(ShapeMode.FILL, new BlockPos(4, 0, 4), 24);
        h.assertTrue(tooMany.problem() == Shapes.Problem.TOO_MANY_BLOCKS, "25-block floor under a 24 limit: " + tooMany.problem());
        h.assertTrue(tooMany.positions().isEmpty(), "refused plan still has positions");
        expect(h, "exactly at the limit", plan(ShapeMode.FILL, new BlockPos(4, 0, 4), 25), 25);
        Shapes.Plan far = plan(ShapeMode.FILL, new BlockPos(5000, 0, 5000), 16);
        h.assertTrue(far.problem() == Shapes.Problem.TOO_LARGE_AREA, "far corner: " + far.problem());
        Shapes.Plan skipped = Shapes.plan(ShapeMode.FILL, O, new BlockPos(2, 2, 2), 100, p -> p.getY() != 1);
        h.assertTrue(skipped.positions().size() == 18, "solid spots should be skipped, got " + skipped.positions().size());
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void brushes(GameTestHelper h) {
        expect(h, "ball r0", Shapes.brush(ShapeMode.BALL, O, 0, 100, p -> true), 1);
        // r=1: centre + 6 faces + 12 edges (corners are just outside r*r+r).
        expect(h, "ball r1", Shapes.brush(ShapeMode.BALL, O, 1, 100, p -> true), 19);
        Shapes.Plan ball = Shapes.brush(ShapeMode.BALL, O, 3, 1000, p -> true);
        Shapes.Plan dome = Shapes.brush(ShapeMode.DOME, O, 3, 1000, p -> true);
        h.assertTrue(dome.positions().stream().allMatch(p -> p.getY() >= 0), "dome dips below its centre");
        long upper = ball.positions().stream().filter(p -> p.getY() >= 0).count();
        h.assertTrue(dome.positions().size() == upper, "dome should be the top half of the ball");
        h.assertTrue(ball.positions().stream().allMatch(p -> p.distSqr(O) <= 12), "ball r3 has a block outside r*r+r");
        h.assertTrue(Shapes.brush(ShapeMode.BALL, O, 3, 10, p -> true).refused(), "ball over the limit not refused");
        h.succeed();
    }
}
