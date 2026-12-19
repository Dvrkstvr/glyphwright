// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.client;

import io.github.dvrkstvr.glyphwright.engine.Clipboard.PastePlan;
import io.github.dvrkstvr.glyphwright.engine.EditRules;
import io.github.dvrkstvr.glyphwright.engine.Placement;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.Direction;
import net.minecraft.world.item.Item;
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
 * @param boxMin     bounding box corner of the planned shape (null without a plan)
 * @param boxMax     opposite bounding box corner
 * @param paste      the planned paste or array (paste modes only)
 * @param shortfall  for a paste: the first block you don't have enough of, and how many are missing
 */
public record ToolPreview(GlyphToolItem tool, ItemStack held, ShapeMode shape, @Nullable BlockPos anchor,
                          @Nullable BlockPos end, @Nullable Shapes.Plan plan, @Nullable BlockItem block,
                          int affordable, boolean aiming, @Nullable BlockPos boxMin, @Nullable BlockPos boxMax,
                          @Nullable PastePlan paste, @Nullable Shortfall shortfall) {

    /** A paste needs {@code missing} more of {@code item} than you carry. */
    public record Shortfall(Item item, int missing) {}

    public boolean free() {
        return affordable == Integer.MAX_VALUE;
    }

    /** The build would be refused for lack of blocks. */
    public boolean missingBlocks() {
        if (paste != null) return shortfall != null;
        return plan != null && !plan.refused() && affordable < plan.blocksNeeded();
    }

    /** The preview for the tool in the main hand, or null if the player isn't holding one. */
    public static @Nullable ToolPreview current(Minecraft mc) {
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) return null;
        ItemStack held = player.getMainHandItem();
        if (!(held.getItem() instanceof GlyphToolItem tool)) return null;

        ShapeMode shape = GlyphToolItem.shape(held);
        boolean pasting = shape == ShapeMode.PASTE || shape == ShapeMode.ARRAY;
        BlockPos anchor = shape.isBrush() || pasting ? null : held.get(ModDataComponents.ANCHOR.get());
        BlockHitResult hit = null;
        if (shape.isBrush()) {
            hit = GlyphToolItem.brushHit(player, mc.getTimer().getGameTimeDeltaPartialTick(true));
        } else if (mc.hitResult instanceof BlockHitResult h && h.getType() == HitResult.Type.BLOCK) {
            hit = h;
        }
        BlockState clicked = hit == null ? null : mc.level.getBlockState(hit.getBlockPos());
        BlockPos target = hit == null ? null : GlyphToolItem.targetFor(mc.level, hit.getBlockPos(), hit.getDirection());

        // Same palette rule as the server: off-hand block, else the block you are looking at.
        BlockItem block;
        if (clicked != null) {
            block = shape.isBrush() ? GlyphToolItem.brushPalette(player, clicked, shape) : GlyphToolItem.paletteBlock(player, clicked);
        } else {
            block = player.getOffhandItem().getItem() instanceof BlockItem offhand ? offhand : null;
        }

        BlockPos end = null;
        Shapes.Plan plan = null;
        BlockPos[] box = null;
        PastePlan paste = null;
        Shortfall shortfall = null;
        if (pasting) {
            if (target != null) {
                paste = cachedPaste(mc.level, tool, held, target, player.getDirection());
                if (paste != null) {
                    box = placementBounds(paste, target);
                    shortfall = shortfall(player, tool, paste);
                }
            }
        } else if (shape == ShapeMode.COPY) {
            // Copy corners are the clicked blocks themselves.
            if (anchor != null) {
                end = hit != null ? hit.getBlockPos() : anchor;
                box = new BlockPos[] {anchor, end};
            }
        } else if (shape.isBrush()) {
            if (hit != null) {
                int radius = GlyphToolItem.radius(held);
                BlockPos center = GlyphToolItem.brushCenter(mc.level, hit, shape, radius);
                end = center;
                plan = cachedPlan(mc.level, tool, held, center, center, radius, block, tool.rulesFor(player));
                box = Shapes.brushBounds(shape, center, radius);
            }
        } else if (anchor != null) {
            end = target != null ? target : anchor;
            plan = cachedPlan(mc.level, tool, held, anchor, end, 0, block, tool.rulesFor(player));
            box = Shapes.bounds(shape, anchor, end);
        }


        int affordable;
        if (block == null) {
            affordable = 0;
        } else if (player.getAbilities().instabuild || tool.tier() == ToolTier.ASCENDED) {
            affordable = Integer.MAX_VALUE;
        } else {
            affordable = PlayerInventorySource.countUsable(player, block);
        }
        return new ToolPreview(tool, held, shape, anchor, end, plan, block, affordable, target != null,
                box == null ? null : box[0], box == null ? null : box[1], paste, shortfall);
    }

    /** The block-aligned bounds of a paste, or just the click spot if it places nothing. */
    private static BlockPos[] placementBounds(PastePlan paste, BlockPos at) {
        if (paste.placements().isEmpty()) return new BlockPos[] {at, at};
        int x0 = Integer.MAX_VALUE, y0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE;
        int x1 = Integer.MIN_VALUE, y1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
        for (Placement p : paste.placements()) {
            x0 = Math.min(x0, p.pos().getX()); y0 = Math.min(y0, p.pos().getY()); z0 = Math.min(z0, p.pos().getZ());
            x1 = Math.max(x1, p.pos().getX()); y1 = Math.max(y1, p.pos().getY()); z1 = Math.max(z1, p.pos().getZ());
        }
        return new BlockPos[] {new BlockPos(x0, y0, z0), new BlockPos(x1, y1, z1)};
    }

    /** The first item the paste needs more of than the player has, or null if it's affordable (or free). */
    private static @Nullable Shortfall shortfall(LocalPlayer player, GlyphToolItem tool, PastePlan paste) {
        if (player.getAbilities().instabuild || tool.tier() == ToolTier.ASCENDED) return null;
        Map<Item, Integer> needed = new LinkedHashMap<>();
        for (Placement p : paste.placements()) {
            if (p.item() != null) needed.merge(p.item(), 1, Integer::sum);
        }
        for (Map.Entry<Item, Integer> e : needed.entrySet()) {
            int have = PlayerInventorySource.countUsable(player, e.getKey());
            if (have < e.getValue()) return new Shortfall(e.getKey(), e.getValue() - have);
        }
        return null;
    }

    private record PasteKey(Level level, BlockPos at, Direction facing, ShapeMode shape, Object clipboard,
                            Object settings, int max, long tick) {}

    private static PasteKey lastPasteKey;
    private static PastePlan lastPaste;

    private static @Nullable PastePlan cachedPaste(Level level, GlyphToolItem tool, ItemStack held, BlockPos at,
                                                             Direction facing) {
        PasteKey key = new PasteKey(level, at, facing, GlyphToolItem.shape(held), held.get(ModDataComponents.CLIPBOARD.get()),
                GlyphToolItem.pasteSettings(held), tool.tier().maxBlocks(), level.getGameTime() / 5);
        if (!key.equals(lastPasteKey)) {
            lastPaste = tool.pastePlan(level, held, at, facing);
            lastPasteKey = key;
        }
        return lastPaste;
    }

    private record PlanKey(Level level, BlockPos anchor, BlockPos end, ShapeMode shape, int radius, int max,
                           @Nullable BlockItem block, EditRules rules, long tick) {}

    private static PlanKey lastKey;
    private static Shapes.Plan lastPlan;

    /**
     * Planning a big box reads many block states, so reuse the plan while nothing that shapes it
     * changed, and refresh it a few times a second to pick up blocks placed or broken nearby.
     */
    private static Shapes.Plan cachedPlan(Level level, GlyphToolItem tool, ItemStack held, BlockPos anchor, BlockPos end,
                                          int radius, @Nullable BlockItem block, EditRules rules) {
        ShapeMode shape = GlyphToolItem.shape(held);
        PlanKey key = new PlanKey(level, anchor, end, shape, radius, tool.tier().maxBlocks(), block, rules,
                level.getGameTime() / 5);
        if (!key.equals(lastKey)) {
            lastPlan = shape.isBrush() ? tool.brushPlan(level, held, anchor, block, rules) : tool.plan(level, held, anchor, end);
            lastKey = key;
        }
        return lastPlan;
    }
}
