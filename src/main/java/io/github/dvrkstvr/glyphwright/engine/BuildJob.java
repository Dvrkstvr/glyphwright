// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.engine;

import io.github.dvrkstvr.glyphwright.engine.cost.CostPolicy;
import io.github.dvrkstvr.glyphwright.engine.source.BlockSource;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.EventHooks;

/**
 * Places a planned list of blocks over several ticks. Items and costs are taken block by
 * block, at the moment of placement, so cancelling (logout, out of food) never loses anything.
 */
final class BuildJob implements Job {
    private final Deque<Placement> remaining;
    private final BlockSource source;
    private final CostPolicy cost;
    private final ItemStack tool;
    private final List<UndoEntry> done = new ArrayList<>();
    private boolean outOfResources;

    BuildJob(List<Placement> plan, BlockSource source, CostPolicy cost, ItemStack tool) {
        this.remaining = new ArrayDeque<>(plan);
        this.source = source;
        this.cost = cost;
        this.tool = tool;
    }

    @Override
    public int tick(ServerLevel level, ServerPlayer player, int budget) {
        int changed = 0;
        while (changed < budget && !remaining.isEmpty()) {
            Placement p = remaining.poll();
            if (!level.isLoaded(p.pos()) || !level.mayInteract(player, p.pos())) continue;
            BlockState before = level.getBlockState(p.pos());
            if (!before.canBeReplaced()) continue;

            if (source.extract(player, p.item(), 1) < 1) {
                outOfResources = true;
                break;
            }
            if (!cost.chargeOne(player, tool)) {
                source.giveBack(player, new ItemStack(p.item()));
                outOfResources = true;
                break;
            }

            // Respect land claims and protection mods: fire the normal place event.
            BlockSnapshot snapshot = BlockSnapshot.create(level.dimension(), level, p.pos());
            level.setBlock(p.pos(), p.state(), Block.UPDATE_ALL);
            if (EventHooks.onBlockPlace(player, snapshot, Direction.UP)) {
                level.setBlock(p.pos(), before, Block.UPDATE_ALL);
                source.giveBack(player, new ItemStack(p.item()));
                continue;
            }
            done.add(new UndoEntry(p.pos(), before, p.state(), p.item()));
            changed++;
        }
        if (outOfResources) remaining.clear();
        return remaining.isEmpty() ? -1 : changed;
    }

    @Override
    public void finish(ServerPlayer player) {
        if (!done.isEmpty()) {
            BuildEngine.history(player).push(new UndoJob.Record(done, source));
        }
        if (outOfResources) {
            player.displayClientMessage(Component.translatable("message.glyphwright.ran_out"), true);
        }
    }
}
