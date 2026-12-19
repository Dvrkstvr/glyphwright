// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.blueprint;

import io.github.dvrkstvr.glyphwright.engine.BuildEngine;
import io.github.dvrkstvr.glyphwright.engine.Clipboard;
import io.github.dvrkstvr.glyphwright.engine.Placement;
import io.github.dvrkstvr.glyphwright.engine.source.PlayerInventorySource;
import io.github.dvrkstvr.glyphwright.tool.GlyphToolItem;
import io.github.dvrkstvr.glyphwright.tool.ToolTier;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Build mode: right-click a ghost with a glyph to build it from your inventory, together with the
 * ghosts joined to it, nearest first, up to the tool's block limit. You only pay for what gets built,
 * and if you run short the rest simply stays a ghost.
 */
public final class BlueprintBuilder {
    private static final int CLICK_INTERVAL = 4;
    private static final Map<UUID, Long> LAST_CLICK = new HashMap<>();

    /** What a click on a ghost would build. */
    public record Plan(List<Placement> placements, int joined, @Nullable Item shortItem, int shortBy) {
        /** Nothing can be built: you lack the item for even the clicked ghost. */
        public boolean nothing() {
            return placements.isEmpty();
        }
    }

    private BlueprintBuilder() {}

    /** A ghost that still needs building: loaded, empty in the world (or something replaceable), not built yet. */
    public static boolean unbuilt(Level level, BlockPos pos, BlockState ghost) {
        if (!level.isLoaded(pos)) return false;
        BlockState real = level.getBlockState(pos);
        return real.getBlock() != ghost.getBlock() && real.canBeReplaced();
    }

    /**
     * Ghosts joined to {@code start} (sharing a face, edge or corner), nearest first, at most {@code max}.
     * Shared by server and preview.
     */
    public static List<BlockPos> connected(Level level, Function<BlockPos, BlockState> ghosts, BlockPos start, int max) {
        List<BlockPos> out = new ArrayList<>();
        BlockState first = ghosts.apply(start);
        if (first == null || !unbuilt(level, start, first) || max <= 0) return out;
        Set<BlockPos> seen = new HashSet<>();
        Deque<BlockPos> queue = new ArrayDeque<>();
        queue.add(start);
        seen.add(start);
        while (!queue.isEmpty() && out.size() < max) {
            BlockPos p = queue.poll();
            out.add(p);
            for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dy == 0 && dz == 0) continue;
                BlockPos n = p.offset(dx, dy, dz);
                if (seen.contains(n)) continue;
                BlockState g = ghosts.apply(n);
                if (g == null || !unbuilt(level, n, g)) continue;
                seen.add(n);
                queue.add(n);
            }
        }
        return out;
    }

    /**
     * Turn the joined ghosts into placements you can afford, bottom-up so supported blocks come after
     * what holds them. {@code free}: creative or the Ascended Glyph, so everything is affordable.
     */
    public static Plan plan(Player player, Level level, Function<BlockPos, BlockState> ghosts, BlockPos start, int max,
                            boolean free) {
        // Look further than the limit so ghosts you can't pay for don't use up the click's budget.
        List<BlockPos> area = connected(level, ghosts, start, free ? max : Math.min(max * 4, max + 4096));
        Map<Item, Integer> left = new HashMap<>();
        List<Placement> out = new ArrayList<>(area.size());
        Item shortItem = null;
        int shortBy = 0;
        for (BlockPos p : area) {
            if (out.size() >= max) break;
            BlockState state = ghosts.apply(p);
            Item item = Clipboard.itemFor(state);
            if (item == null) continue;
            if (!free) {
                int have = left.computeIfAbsent(item, it -> PlayerInventorySource.countUsable(player, it));
                if (have <= 0) {
                    if (shortItem == null || shortItem == item) {
                        shortItem = item;
                        shortBy++;
                    }
                    continue;
                }
                left.put(item, have - 1);
            }
            out.add(new Placement(p, state, item));
        }
        out.sort((a, b) -> Integer.compare(a.pos().getY(), b.pos().getY()));
        return new Plan(List.copyOf(out), area.size(), shortItem, shortBy);
    }

    public static boolean freeFor(Player player, GlyphToolItem tool) {
        return player.getAbilities().instabuild || tool.tier() == ToolTier.ASCENDED;
    }

    /** Server side of a click on a ghost. */
    public static void build(ServerPlayer sp, BlockPos pos) {
        if (DesignMode.isActive(sp)) return;
        ItemStack held = sp.getMainHandItem();
        if (!(held.getItem() instanceof GlyphToolItem tool)) return;
        if (sp.isSpectator() || !sp.isAlive() || !sp.mayBuild()) return;
        long now = sp.serverLevel().getGameTime();
        Long last = LAST_CLICK.get(sp.getUUID());
        if (last != null && now >= last && now - last < CLICK_INTERVAL) return;
        if (!sp.canInteractWithBlock(pos, 1.0) || !inSight(sp, pos)) return;

        Blueprint bp = DesignMode.blueprint(sp);
        Plan plan = plan(sp, sp.level(), bp::get, pos, tool.tier().maxBlocks(), freeFor(sp, tool));
        if (plan.nothing()) {
            if (plan.shortItem() != null) {
                sp.displayClientMessage(Component.translatable("message.glyphwright.build_missing", plan.shortItem().getDescription())
                        .withStyle(ChatFormatting.RED), true);
            }
            return;
        }
        LAST_CLICK.put(sp.getUUID(), now);
        Component refusal = BuildEngine.submit(sp, held, plan.placements(), tool.sourceFor(sp), tool.costFor(sp), tool.rulesFor(sp));
        if (refusal != null) {
            sp.displayClientMessage(refusal.copy().withStyle(ChatFormatting.RED), true);
            return;
        }
        if (plan.shortItem() != null) {
            sp.displayClientMessage(Component.translatable("message.glyphwright.build_partial", plan.placements().size(),
                    plan.shortBy(), plan.shortItem().getDescription()).withStyle(ChatFormatting.GOLD), true);
        } else {
            sp.displayClientMessage(Component.translatable("message.glyphwright.build_ghosts", plan.placements().size()), true);
        }
    }

    /** Nothing real between your eyes and the ghost (ghosts sit in empty space, so the ray must reach it). */
    private static boolean inSight(ServerPlayer sp, BlockPos pos) {
        Vec3 eye = sp.getEyePosition();
        BlockHitResult hit = sp.level().clip(new ClipContext(eye, Vec3.atCenterOf(pos), ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, sp));
        return hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(pos);
    }

    public static void forget(UUID player) {
        LAST_CLICK.remove(player);
    }
}
