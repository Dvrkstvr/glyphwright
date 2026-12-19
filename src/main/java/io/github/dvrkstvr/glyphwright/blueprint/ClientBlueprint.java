// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.blueprint;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * The local player's copy of their blueprint and Design mode status. Plain data with no client-only
 * imports, so the network handlers can fill it without loading client classes on a server.
 */
public final class ClientBlueprint {
    private static final Map<BlockPos, BlockState> GHOSTS = new HashMap<>();
    private static int version;
    private static boolean design;
    private static Vec3 entry = Vec3.ZERO;
    private static int maxDistance;

    private ClientBlueprint() {}

    public static void apply(boolean full, List<Long> positions, List<Integer> states) {
        if (full) GHOSTS.clear();
        int n = Math.min(positions.size(), states.size());
        for (int i = 0; i < n; i++) {
            BlockPos pos = BlockPos.of(positions.get(i));
            BlockState state = Block.stateById(states.get(i));
            if (state.isAir()) GHOSTS.remove(pos);
            else GHOSTS.put(pos, state);
        }
        version++;
    }

    public static void setDesign(boolean active, Vec3 from, int distance) {
        design = active;
        entry = from;
        maxDistance = distance;
    }

    /** Forget everything (leaving a world or server). */
    public static void reset() {
        GHOSTS.clear();
        version++;
        design = false;
    }

    public static @Nullable BlockState get(BlockPos pos) {
        return GHOSTS.get(pos);
    }

    public static Map<BlockPos, BlockState> ghosts() {
        return Collections.unmodifiableMap(GHOSTS);
    }

    /** Bumped on every change, so caches know when to rebuild. */
    public static int version() {
        return version;
    }

    public static boolean designActive() {
        return design;
    }

    public static Vec3 entry() {
        return entry;
    }

    public static int maxDistance() {
        return maxDistance;
    }
}
