// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.engine;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/** A unit of world editing that runs a little every tick until done. */
interface Job {
    /**
     * Do up to {@code budget} block changes.
     * @return how many changes were made this tick, or -1 when the job is finished.
     */
    int tick(ServerLevel level, ServerPlayer player, int budget);

    /** Called once when the job ends, whether it finished or was cancelled. */
    default void finish(ServerPlayer player) {}
}
