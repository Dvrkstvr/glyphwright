// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.engine;

import io.github.dvrkstvr.glyphwright.GlyphwrightConfig;
import io.github.dvrkstvr.glyphwright.engine.cost.CostPolicy;
import io.github.dvrkstvr.glyphwright.engine.source.BlockSource;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.jetbrains.annotations.Nullable;

/**
 * The single pipeline every tool action goes through:
 * plan -> price check -> queued, tick-budgeted execution -> undo record.
 * Tiers and modules only change the {@link BlockSource}, the {@link CostPolicy} and the limits.
 */
public final class BuildEngine {
    private record Active(ResourceKey<Level> dimension, Deque<Job> queue) {}

    private static final Map<UUID, Active> ACTIVE = new LinkedHashMap<>();
    private static final Map<UUID, UndoHistory> HISTORY = new HashMap<>();

    private BuildEngine() {}

    public static void registerEvents(IEventBus bus) {
        bus.addListener(ServerTickEvent.Post.class, e -> tick(e.getServer()));
        bus.addListener(PlayerEvent.PlayerLoggedOutEvent.class, e -> {
            ACTIVE.remove(e.getEntity().getUUID());
            HISTORY.remove(e.getEntity().getUUID());
        });
    }

    /**
     * Price-check a plan and queue it. Nothing is taken from the player until each block is placed.
     * @return null if queued, else the reason it was refused.
     */
    public static @Nullable Component submit(ServerPlayer player, ItemStack tool, List<Placement> plan,
                                             BlockSource source, CostPolicy cost, EditRules rules) {
        if (plan.isEmpty()) return Component.translatable("message.glyphwright.nothing_to_place");

        Map<Item, Integer> needed = new HashMap<>();
        for (Placement p : plan) {
            if (p.item() != null) needed.merge(p.item(), 1, Integer::sum);
        }
        for (Map.Entry<Item, Integer> e : needed.entrySet()) {
            int have = source.count(player, e.getKey());
            if (have < e.getValue()) {
                return Component.translatable("message.glyphwright.missing_blocks",
                        e.getValue() - have, e.getKey().getDescription());
            }
        }
        Component refusal = cost.check(player, tool, plan.size());
        if (refusal != null) return refusal;

        enqueue(player, new BuildJob(plan, source, cost, tool, rules));
        return null;
    }

    /** Undo the player's most recent build. @return false if there was nothing to undo. */
    public static boolean undo(ServerPlayer player) {
        UndoJob.Record record = history(player).pop();
        if (record == null) return false;
        enqueue(player, new UndoJob(record));
        return true;
    }

    static UndoHistory history(ServerPlayer player) {
        return HISTORY.computeIfAbsent(player.getUUID(), id -> new UndoHistory());
    }

    private static void enqueue(ServerPlayer player, Job job) {
        Active active = ACTIVE.get(player.getUUID());
        if (active == null || active.dimension() != player.level().dimension()) {
            active = new Active(player.level().dimension(), new ArrayDeque<>());
            ACTIVE.put(player.getUUID(), active);
        }
        active.queue().add(job);
    }

    private static void tick(MinecraftServer server) {
        int budgetPerPlayer = GlyphwrightConfig.BLOCKS_PER_TICK.get();
        Iterator<Map.Entry<UUID, Active>> it = ACTIVE.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, Active> entry = it.next();
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            ServerLevel level = server.getLevel(entry.getValue().dimension());
            Deque<Job> queue = entry.getValue().queue();
            // Jobs are bound to the dimension they were started in; drop them if the player left it.
            if (player == null || level == null || player.level() != level) {
                it.remove();
                continue;
            }
            int budget = budgetPerPlayer;
            while (budget > 0 && !queue.isEmpty()) {
                Job job = queue.peek();
                int used = job.tick(level, player, budget);
                if (used < 0) {
                    queue.poll();
                    job.finish(player);
                } else {
                    budget -= Math.max(used, 1);
                }
            }
            if (queue.isEmpty()) it.remove();
        }
    }
}
