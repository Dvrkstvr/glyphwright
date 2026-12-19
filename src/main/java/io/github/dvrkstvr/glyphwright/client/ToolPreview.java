// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.client;

import io.github.dvrkstvr.glyphwright.engine.ShapeMode;
import io.github.dvrkstvr.glyphwright.engine.Shapes;
import io.github.dvrkstvr.glyphwright.engine.source.PlayerInventorySource;
import io.github.dvrkstvr.glyphwright.registry.ModDataComponents;
import io.github.dvrkstvr.glyphwright.tool.GlyphToolItem;
import io.github.dvrkstvr.glyphwright.tool.ToolTier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.jetbrains.annotations.Nullable;

/**
 * What the held tool would do right now, worked out once on the client with the same rules the
 * server uses. Shared by the ghost renderer and the on-screen hint so they never disagree.
 *
 * @param anchor     start point, or null if none is set
 * @param end        the spot the second click would use (the anchor itself when not aiming at a block)
 * @param plan       the planned build, or null when there is no start point
 * @param block      the block that would be placed, or null if there is none
 * @param affordable how many of that block the player can use ({@link Integer#MAX_VALUE} when free)
 * @param aiming     the crosshair is on a block, so a right-click would actually do something
 */
public record ToolPreview(GlyphToolItem tool, ItemStack held, ShapeMode shape, @Nullable BlockPos anchor,
                          @Nullable BlockPos end, @Nullable Shapes.Plan plan, @Nullable BlockItem block,
                          int affordable, boolean aiming) {

    public boolean free() {
        return affordable == Integer.MAX_VALUE;
    }

    /** The build would be refused for lack of blocks. */
    public boolean missingBlocks() {
        return plan != null && !plan.refused() && affordable < plan.positions().size();
    }

    /** The preview for the tool in the main hand, or null if the player isn't holding one. */
    public static @Nullable ToolPreview current(Minecraft mc) {
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) return null;
        ItemStack held = player.getMainHandItem();
        if (!(held.getItem() instanceof GlyphToolItem tool)) return null;

        BlockPos anchor = held.get(ModDataComponents.ANCHOR.get());
        BlockState clicked = null;
        BlockPos target = null;
        if (mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
            clicked = mc.level.getBlockState(hit.getBlockPos());
            target = GlyphToolItem.targetFor(mc.level, hit.getBlockPos(), hit.getDirection());
        }
        BlockPos end = anchor == null ? target : target != null ? target : anchor;
        Shapes.Plan plan = anchor == null ? null : cachedPlan(mc.level, tool, held, anchor, end);

        // Same palette rule as the server: off-hand block, else the block you are looking at.
        BlockItem block = clicked != null
                ? GlyphToolItem.paletteBlock(player, clicked)
                : player.getOffhandItem().getItem() instanceof BlockItem offhand ? offhand : null;

        int affordable;
        if (block == null) {
            affordable = 0;
        } else if (player.getAbilities().instabuild || tool.tier() == ToolTier.CREATIVE) {
            affordable = Integer.MAX_VALUE;
        } else {
            affordable = PlayerInventorySource.countUsable(player, block);
        }
        return new ToolPreview(tool, held, GlyphToolItem.shape(held), anchor, end, plan, block, affordable,
                target != null);
    }

    private record PlanKey(Level level, BlockPos anchor, BlockPos end, ShapeMode shape, int max, long tick) {}

    private static PlanKey lastKey;
    private static Shapes.Plan lastPlan;

    /**
     * Planning a big box reads many block states, so reuse the plan while nothing that shapes it
     * changed, and refresh it a few times a second to pick up blocks placed or broken nearby.
     */
    private static Shapes.Plan cachedPlan(Level level, GlyphToolItem tool, ItemStack held, BlockPos anchor, BlockPos end) {
        PlanKey key = new PlanKey(level, anchor, end, GlyphToolItem.shape(held), tool.tier().maxBlocks(),
                level.getGameTime() / 5);
        if (!key.equals(lastKey)) {
            lastPlan = tool.plan(level, held, anchor, end);
            lastKey = key;
        }
        return lastPlan;
    }
}
