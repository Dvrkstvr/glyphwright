// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.engine;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;

/**
 * Pure shape math, shared by the server (to build) and the client (to preview), so the
 * ghost you see is always exactly what gets placed.
 */
public final class Shapes {
    private Shapes() {}

    /** A 3D line from {@code a} to {@code b} inclusive, capped at {@code max} blocks. */
    public static List<BlockPos> line(BlockPos a, BlockPos b, int max) {
        int dx = b.getX() - a.getX();
        int dy = b.getY() - a.getY();
        int dz = b.getZ() - a.getZ();
        int steps = Math.max(Math.abs(dx), Math.max(Math.abs(dy), Math.abs(dz)));
        Set<BlockPos> out = new LinkedHashSet<>();
        for (int i = 0; i <= steps && out.size() < max; i++) {
            double t = steps == 0 ? 0 : (double) i / steps;
            out.add(new BlockPos(
                    a.getX() + (int) Math.round(dx * t),
                    a.getY() + (int) Math.round(dy * t),
                    a.getZ() + (int) Math.round(dz * t)));
        }
        return new ArrayList<>(out);
    }
}
