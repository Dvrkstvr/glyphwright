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
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.level.BlockEvent;
import org.jetbrains.annotations.Nullable;

/**
 * Applies a planned list of changes over several ticks. Items and costs are taken change by
 * change, at the moment it happens, so cancelling (logout, out of food) never loses anything.
 */
final class BuildJob implements Job {
    private final Deque<Placement> remaining;
    private final BlockSource source;
    private final CostPolicy cost;
    private final ItemStack tool;
    private final EditRules rules;
    private final List<UndoEntry> done = new ArrayList<>();
    private boolean outOfResources;

    BuildJob(List<Placement> plan, BlockSource source, CostPolicy cost, ItemStack tool, EditRules rules) {
        this.remaining = new ArrayDeque<>(plan);
        this.source = source;
        this.cost = cost;
        this.tool = tool;
        this.rules = rules;
    }

    @Override
    public int tick(ServerLevel level, ServerPlayer player, int budget) {
        int changed = 0;
        while (changed < budget && !remaining.isEmpty()) {
            Placement p = remaining.poll();
            if (!level.isLoaded(p.pos()) || !level.mayInteract(player, p.pos())) continue;
            BlockState before = level.getBlockState(p.pos());
            boolean breaks = p.action() != Placement.Action.PLACE;
            if (breaks ? !rules.canBreak(level, p.pos(), before) : !before.canBeReplaced()) continue;
            if (p.action() == Placement.Action.REPLACE && before == p.state()) continue;

            if (p.item() != null && source.extract(player, p.item(), 1) < 1) {
                outOfResources = true;
                break;
            }
            if (!cost.chargeOne(player, tool)) {
                if (p.item() != null) source.giveBack(player, new ItemStack(p.item()));
                outOfResources = true;
                break;
            }

            // Respect land claims and protection mods: fire the normal break and place events.
            if (breaks) {
                BlockEvent.BreakEvent event = new BlockEvent.BreakEvent(level, p.pos(), before, player);
                if (NeoForge.EVENT_BUS.post(event).isCanceled()) {
                    if (p.item() != null) source.giveBack(player, new ItemStack(p.item()));
                    continue;
                }
            }
            List<ItemStack> drops = breaks ? Block.getDrops(before, level, p.pos(), null, player, tool) : List.of();

            BlockSnapshot snapshot = BlockSnapshot.create(level.dimension(), level, p.pos());
            level.setBlock(p.pos(), p.state(), Block.UPDATE_ALL);
            if (p.item() != null && EventHooks.onBlockPlace(player, snapshot, Direction.UP)) {
                level.setBlock(p.pos(), before, Block.UPDATE_ALL);
                source.giveBack(player, new ItemStack(p.item()));
                continue;
            }
            if (breaks) {
                level.levelEvent(2001, p.pos(), Block.getId(before)); // break particles and sound
                giveDrops(level, player, p, drops);
            }
            done.add(new UndoEntry(p.pos(), before, p.state(), p.item(), breaks ? itemOf(before) : null));
            changed++;
        }
        if (outOfResources) remaining.clear();
        return remaining.isEmpty() ? -1 : changed;
    }

    private void giveDrops(ServerLevel level, ServerPlayer player, Placement p, List<ItemStack> drops) {
        for (ItemStack drop : drops) {
            if (drop.isEmpty()) continue;
            switch (rules.drops()) {
                case WORLD -> Block.popResource(level, p.pos(), drop);
                case INVENTORY -> {
                    if (!player.getInventory().add(drop)) player.drop(drop, false);
                }
                case NONE -> {}
            }
        }
    }

    /** The item that undo must pay to put a broken block back, or null when it has none. */
    private static @Nullable Item itemOf(BlockState state) {
        Item item = state.getBlock().asItem();
        return item == Items.AIR || state.is(Blocks.AIR) ? null : item;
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
