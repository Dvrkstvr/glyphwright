// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.client;

import io.github.dvrkstvr.glyphwright.GlyphwrightConfig;
import io.github.dvrkstvr.glyphwright.blueprint.BlueprintBuilder;
import io.github.dvrkstvr.glyphwright.blueprint.ClientBlueprint;
import io.github.dvrkstvr.glyphwright.blueprint.DesignMode;
import io.github.dvrkstvr.glyphwright.engine.Clipboard.PastePlan;
import io.github.dvrkstvr.glyphwright.engine.EditRules;
import io.github.dvrkstvr.glyphwright.engine.Placement;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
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
import net.minecraft.world.level.block.Block;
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
 * @param state      the exact state ghosts show (Design mode orients it like a real placement), or null for the default
 * @param design     this is a Design-mode preview: free ghosts, not a real build
 * @param build      Build mode: you aim at a ghost, and this is what a right-click builds from it
 */
public record ToolPreview(GlyphToolItem tool, ItemStack held, ShapeMode shape, @Nullable BlockPos anchor,
                          @Nullable BlockPos end, @Nullable Shapes.Plan plan, @Nullable BlockItem block,
                          int affordable, boolean aiming, @Nullable BlockPos boxMin, @Nullable BlockPos boxMax,
                          @Nullable PastePlan paste, @Nullable Shortfall shortfall, @Nullable BlockState state,
                          boolean design, @Nullable BlueprintBuilder.Plan build) {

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
        if (ClientBlueprint.designActive()) return designPreview(mc, player, held, tool, shape);
        if (!player.isShiftKeyDown() && !ClientBlueprint.ghosts().isEmpty()) {
            DesignRaycast.Hit aim = DesignRaycast.pick(player, mc.getTimer().getGameTimeDeltaPartialTick(true),
                    player.blockInteractionRange());
            if (aim != null && aim.ghost()) {
                BlockPos at = aim.hit().getBlockPos();
                BlockState ghost = ClientBlueprint.get(at);
                if (ghost != null && BlueprintBuilder.unbuilt(mc.level, at, ghost)) {
                    BlueprintBuilder.Plan build = (BlueprintBuilder.Plan) cachedDesign(
                            new DesignKey(mc.level, at, null, shape, null, player.getInventory().getTimesChanged(),
                                    BlueprintBuilder.freeFor(player, tool), -1, tool.tier().maxBlocks()),
                            () -> BlueprintBuilder.plan(player, mc.level, ClientBlueprint::get, at, tool.tier().maxBlocks(),
                                    BlueprintBuilder.freeFor(player, tool)));
                    BlockItem item = ghost.getBlock().asItem() instanceof BlockItem bi ? bi : null;
                    return new ToolPreview(tool, held, shape, null, at, null, item, Integer.MAX_VALUE, true, at, at,
                            null, null, ghost, false, build);
                }
            }
        }
        boolean pasting = shape == ShapeMode.PASTE || shape == ShapeMode.ARRAY;
        BlockPos anchor = shape.usesAnchor() ? held.get(ModDataComponents.ANCHOR.get()) : null;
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
                box = shape == ShapeMode.TERRAIN ? editBounds(plan, center) : Shapes.brushBounds(shape, center, radius);
            }
        } else if (shape == ShapeMode.SINGLE) {
            if (target != null) {
                end = target;
                plan = cachedPlan(mc.level, tool, held, target, target, 0, block, tool.rulesFor(player));
                box = new BlockPos[] {target, target};
            }
        } else if (anchor != null) {
            end = target != null ? target : anchor;
            plan = cachedPlan(mc.level, tool, held, anchor, end, 0, block, tool.rulesFor(player));
            box = Shapes.bounds(shape, anchor, end);
        }


        int affordable;
        if (player.getAbilities().instabuild || tool.tier() == ToolTier.ASCENDED) {
            affordable = Integer.MAX_VALUE;
        } else if (plan != null && plan.layers() != null) {
            affordable = layersAffordable(player, plan) ? Integer.MAX_VALUE : 0;
        } else if (block == null) {
            affordable = 0;
        } else {
            affordable = PlayerInventorySource.countUsable(player, block);
        }
        return new ToolPreview(tool, held, shape, anchor, end, plan, block, affordable, target != null,
                box == null ? null : box[0], box == null ? null : box[1], paste, shortfall, null, false, null);
    }

    /** The box around what a plan actually touches (the terrain brush's reach is much taller than its hills). */
    private static BlockPos[] editBounds(Shapes.Plan plan, BlockPos center) {
        int x0 = center.getX(), y0 = center.getY(), z0 = center.getZ(), x1 = x0, y1 = y0, z1 = z0;
        for (List<BlockPos> list : List.of(plan.positions(), plan.replace(), plan.remove())) {
            for (BlockPos p : list) {
                x0 = Math.min(x0, p.getX()); y0 = Math.min(y0, p.getY()); z0 = Math.min(z0, p.getZ());
                x1 = Math.max(x1, p.getX()); y1 = Math.max(y1, p.getY()); z1 = Math.max(z1, p.getZ());
            }
        }
        return new BlockPos[] {new BlockPos(x0, y0, z0), new BlockPos(x1, y1, z1)};
    }

    /** Whether the inventory holds enough of every layer block the terrain brush would use. */
    private static boolean layersAffordable(LocalPlayer player, Shapes.Plan plan) {
        java.util.Map<net.minecraft.world.item.Item, Integer> needed = new java.util.HashMap<>();
        for (BlockState s : plan.layers().values()) needed.merge(s.getBlock().asItem(), 1, Integer::sum);
        for (var e : needed.entrySet()) {
            if (PlayerInventorySource.countUsable(player, e.getKey()) < e.getValue()) return false;
        }
        return true;
    }

    /** Design mode: aim includes ghosts, everything is free, and new ghosts only go where there's nothing yet. */
    @SuppressWarnings("unchecked")
    private static ToolPreview designPreview(Minecraft mc, LocalPlayer player, ItemStack held, GlyphToolItem tool,
                                             ShapeMode shape) {
        Level level = mc.level;
        DesignRaycast.Hit aim = DesignRaycast.pick(player, mc.getTimer().getGameTimeDeltaPartialTick(true));
        BlockPos anchor = shape.usesAnchor() ? held.get(ModDataComponents.ANCHOR.get()) : null;
        Block designBlock = held.get(ModDataComponents.DESIGN_BLOCK.get());
        BlockItem block = designBlock != null && designBlock.asItem() instanceof BlockItem item ? item : null;

        BlockPos target = null, corner = null;
        BlockState state = null;
        if (aim != null) {
            BlockHitResult hit = aim.hit();
            corner = hit.getBlockPos();
            target = !aim.ghost() && level.getBlockState(corner).canBeReplaced() ? corner : corner.relative(hit.getDirection());
            if (designBlock != null && DesignMode.designable(designBlock) && DesignMode.carries(player, held, designBlock)) {
                state = DesignMode.placementState(player, designBlock, target, hit.getDirection(), hit.getLocation());
            }
        }
        int room = GlyphwrightConfig.BLUEPRINT_MAX_GHOSTS.get() - ClientBlueprint.ghosts().size();
        int max = Math.min(GlyphwrightConfig.DESIGN_MAX_PER_ACTION.get(), Math.max(room, 0));
        Predicate<BlockPos> free = p -> level.isLoaded(p) && !level.isOutsideBuildHeight(p)
                && level.getBlockState(p).canBeReplaced() && ClientBlueprint.get(p) == null;

        BlockPos end = null;
        Shapes.Plan plan = null;
        PastePlan paste = null;
        BlockPos[] box = null;
        if (shape == ShapeMode.COPY) {
            if (anchor != null) {
                end = corner != null ? corner : anchor;
                box = new BlockPos[] {anchor, end};
            }
        } else if (shape == ShapeMode.PASTE || shape == ShapeMode.ARRAY) {
            if (target != null) {
                BlockPos at = target;
                Direction facing = player.getDirection();
                paste = (PastePlan) cachedDesign(new DesignKey(level, at, null, shape, facing, held.get(ModDataComponents.CLIPBOARD.get()),
                        GlyphToolItem.pasteSettings(held), null, max),
                        () -> carriedOnly(player, held, GlyphToolItem.pastePlan(held, at, facing, max, free)));
                if (paste != null) box = placementBounds(paste, at);
            }
        } else if (shape == ShapeMode.MOVE) {
            if (aim != null && aim.ghost()) {
                BlockPos at = aim.hit().getBlockPos();
                int cap = Math.min(GlyphwrightConfig.CLIPBOARD_MAX_BLOCKS.get(), GlyphwrightConfig.DESIGN_MAX_PER_ACTION.get());
                List<BlockPos> group = (List<BlockPos>) cachedDesign(new DesignKey(level, at, null, shape, null, null, null, -2, cap),
                        () -> DesignMode.structure(ClientBlueprint::get, at, cap + 1));
                plan = group.size() > cap ? Shapes.Plan.refused(Shapes.Problem.TOO_MANY_BLOCKS)
                        : new Shapes.Plan(group, List.of(), List.of(), Shapes.Problem.NONE);
                box = group.isEmpty() ? new BlockPos[] {at, at} : boundsOf(group);
                end = at;
            }
        } else if (shape.isTerrain() || state == null) {
            // Terrain brushes don't work on ghosts; without a block there's nothing to show.
        } else if (shape.isBrush()) {
            int r = GlyphToolItem.radius(held);
            Direction face = aim.hit().getDirection();
            BlockPos center = shape == ShapeMode.BALL ? target.relative(face, r) : target;
            end = center;
            plan = (Shapes.Plan) cachedDesign(new DesignKey(level, center, null, shape, null, null, null, r, max),
                    () -> Shapes.brush(shape, center, r, max, free));
            box = Shapes.brushBounds(shape, center, r);
        } else if (shape == ShapeMode.SINGLE || anchor == null) {
            BlockPos at = target;
            end = at;
            plan = (Shapes.Plan) cachedDesign(new DesignKey(level, at, null, ShapeMode.SINGLE, null, null, null, 0, max),
                    () -> Shapes.plan(ShapeMode.SINGLE, at, at, max, free));
            box = new BlockPos[] {at, at};
            if (anchor == null && shape != ShapeMode.SINGLE) {
                plan = null; // first click only sets the start point: outline the spot, no ghost yet
            }
        } else {
            BlockPos to = target;
            end = to;
            plan = (Shapes.Plan) cachedDesign(new DesignKey(level, anchor, to, shape, null, null, null, 0, max),
                    () -> Shapes.plan(shape, anchor, to, max, free));
            box = Shapes.bounds(shape, anchor, to);
        }
        return new ToolPreview(tool, held, shape, anchor, end, plan, block, Integer.MAX_VALUE, aim != null,
                box == null ? null : box[0], box == null ? null : box[1], paste, null, state, true, null);
    }

    private static BlockPos[] boundsOf(List<BlockPos> positions) {
        int x0 = Integer.MAX_VALUE, y0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE;
        int x1 = Integer.MIN_VALUE, y1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
        for (BlockPos p : positions) {
            x0 = Math.min(x0, p.getX()); y0 = Math.min(y0, p.getY()); z0 = Math.min(z0, p.getZ());
            x1 = Math.max(x1, p.getX()); y1 = Math.max(y1, p.getY()); z1 = Math.max(z1, p.getZ());
        }
        return new BlockPos[] {new BlockPos(x0, y0, z0), new BlockPos(x1, y1, z1)};
    }

    /** Design mode only ghosts blocks you carry: drop the rest from a paste preview, like the server does. */
    private static @Nullable PastePlan carriedOnly(LocalPlayer player, ItemStack held, @Nullable PastePlan plan) {
        if (plan == null || plan.refused()) return plan;
        java.util.List<Placement> kept = new java.util.ArrayList<>(plan.placements().size());
        for (Placement p : plan.placements()) {
            if (DesignMode.carries(player, held, p.state().getBlock())) kept.add(p);
        }
        return new PastePlan(java.util.List.copyOf(kept), plan.problem());
    }

    private record DesignKey(Level level, BlockPos a, @Nullable BlockPos b, ShapeMode shape, @Nullable Direction facing,
                             @Nullable Object clipboard, @Nullable Object settings, @Nullable Integer radius, int max) {}

    private static DesignKey lastDesignKey;
    private static int lastDesignVersion = -1;
    private static long lastDesignTick;
    private static Object lastDesign;

    /** Same idea as the build cache, plus a refresh whenever the blueprint itself changes. */
    private static Object cachedDesign(DesignKey key, java.util.function.Supplier<Object> compute) {
        long tick = key.level().getGameTime() / 5;
        if (!key.equals(lastDesignKey) || ClientBlueprint.version() != lastDesignVersion || tick != lastDesignTick) {
            lastDesign = compute.get();
            lastDesignKey = key;
            lastDesignVersion = ClientBlueprint.version();
            lastDesignTick = tick;
        }
        return lastDesign;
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
                           @Nullable BlockItem block, EditRules rules, long tick, boolean lower, int inventory) {}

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
                level.getGameTime() / 5, GlyphToolItem.terrainLower(held), Minecraft.getInstance().player.getInventory().getTimesChanged());
        if (!key.equals(lastKey)) {
            lastPlan = shape.isBrush() ? tool.brushPlan(level, Minecraft.getInstance().player, held, anchor, block, rules) : tool.plan(level, held, anchor, end);
            lastKey = key;
        }
        return lastPlan;
    }
}
