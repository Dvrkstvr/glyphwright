// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.engine;

import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Blocks;

import io.github.dvrkstvr.glyphwright.engine.source.BlockSource;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;

/** Reverts one recorded build, newest block first, returning the items to their source. */
final class UndoJob implements Job {
    record Record(List<UndoEntry> entries, BlockSource source) {}

    private final Record record;
    private int index;
    private int unpaid;

    UndoJob(Record record) {
        this.record = record;
        this.index = record.entries().size() - 1;
    }

    @Override
    public int tick(ServerLevel level, ServerPlayer player, int budget) {
        int changed = 0;
        while (changed < budget && index >= 0) {
            UndoEntry e = record.entries().get(index--);
            if (!level.isLoaded(e.pos())) continue;
            // Only revert blocks nobody has changed since; never undo someone else's work.
            if (level.getBlockState(e.pos()) != e.after()) continue;
            // A broken block only comes back if you can pay for it again (its drops already went to you).
            boolean canRestore = e.restoreItem() == null || record.source().extract(player, e.restoreItem(), 1) == 1;
            if (!canRestore) {
                unpaid++;
                if (e.item() == null) continue; // a plain removal: nothing of ours to take back
            }
            level.setBlock(e.pos(), canRestore ? e.before() : Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            if (e.item() != null) record.source().giveBack(player, new ItemStack(e.item()));
            changed++;
        }
        return index < 0 ? -1 : changed;
    }

    @Override
    public void finish(ServerPlayer player) {
        if (unpaid > 0) {
            player.displayClientMessage(Component.translatable("message.glyphwright.undo_unpaid", unpaid), true);
        }
    }
}
