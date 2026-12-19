// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.tool;

import io.github.dvrkstvr.glyphwright.GlyphwrightConfig;
import io.github.dvrkstvr.glyphwright.engine.BuildEngine;
import io.github.dvrkstvr.glyphwright.engine.Clipboard;
import io.github.dvrkstvr.glyphwright.engine.PasteSettings;
import io.github.dvrkstvr.glyphwright.engine.EditRules;
import io.github.dvrkstvr.glyphwright.engine.TerrainBrushes;
import io.github.dvrkstvr.glyphwright.engine.Placement;
import io.github.dvrkstvr.glyphwright.engine.ShapeMode;
import io.github.dvrkstvr.glyphwright.engine.Shapes;
import io.github.dvrkstvr.glyphwright.engine.cost.CostPolicy;
import io.github.dvrkstvr.glyphwright.engine.cost.EnergyCost;
import io.github.dvrkstvr.glyphwright.engine.cost.FreeCost;
import io.github.dvrkstvr.glyphwright.engine.source.BlockSource;
import io.github.dvrkstvr.glyphwright.engine.source.CreativeSource;
import io.github.dvrkstvr.glyphwright.registry.ModDataComponents;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Tiers;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * Shared behaviour for every tier. First slice: a two-click line tool.
 * <ul>
 *   <li>Right-click a block: set the start point (first click) or build the line (second click).</li>
 *   <li>The block placed is the one in your off hand, or else the block you clicked.</li>
 *   <li>Sneak + right-click: clear the start point, or undo the last build if none is set.</li>
 * </ul>
 */
public class GlyphToolItem extends Item {
    private final ToolTier tier;

    public GlyphToolItem(ToolTier tier, Properties properties) {
        super(properties);
        this.tier = tier;
    }

    public ToolTier tier() {
        return tier;
    }

    /** Where a click on this face would put a block: the clicked block if replaceable, else in front of it. */
    public static BlockPos targetFor(Level level, BlockPos clicked, net.minecraft.core.Direction face) {
        return level.getBlockState(clicked).canBeReplaced() ? clicked : clicked.relative(face);
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        Player player = ctx.getPlayer();
        if (player == null) return InteractionResult.PASS;
        if (player.isShiftKeyDown()) return sneakUse(ctx.getLevel(), player, ctx.getItemInHand());
        if (!(player instanceof ServerPlayer sp)) return InteractionResult.SUCCESS;

        ItemStack tool = ctx.getItemInHand();
        ShapeMode mode = shape(tool);
        if (mode.isBrush()) return brushUse(sp, tool);
        if (mode == ShapeMode.MOVE) {
            sp.displayClientMessage(Component.translatable("message.glyphwright.move_design_only"), true);
            return InteractionResult.FAIL;
        }
        BlockPos target = targetFor(ctx.getLevel(), ctx.getClickedPos(), ctx.getClickedFace());
        if (mode == ShapeMode.PASTE || mode == ShapeMode.ARRAY) return pasteUse(sp, tool, target);
        if (mode == ShapeMode.SINGLE) {
            BlockItem single = paletteBlock(sp, ctx.getLevel().getBlockState(ctx.getClickedPos()));
            return submitPlan(sp, tool, plan(ctx.getLevel(), tool, target, target), single)
                    ? InteractionResult.CONSUME : InteractionResult.FAIL;
        }
        // Copy corners are the blocks you click; build corners are the spots in front of them.
        if (mode == ShapeMode.COPY) target = ctx.getClickedPos();
        BlockPos anchor = tool.get(ModDataComponents.ANCHOR.get());
        if (anchor == null) {
            tool.set(ModDataComponents.ANCHOR.get(), target);
            sp.displayClientMessage(Component.translatable("message.glyphwright.anchor_set"), true);
            return InteractionResult.CONSUME;
        }

        if (mode == ShapeMode.COPY) return copyUse(sp, tool, anchor, target);
        BlockItem block = paletteBlock(sp, ctx.getLevel().getBlockState(ctx.getClickedPos()));
        if (!submitPlan(sp, tool, plan(ctx.getLevel(), tool, anchor, target), block)) return InteractionResult.FAIL;
        tool.remove(ModDataComponents.ANCHOR.get());
        return InteractionResult.CONSUME;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!player.isShiftKeyDown()) {
            // Brushes reach past normal block reach, so a click "in the air" can still paint far away.
            if (!shape(stack).isBrush() || hand != InteractionHand.MAIN_HAND) return InteractionResultHolder.pass(stack);
            if (!(player instanceof ServerPlayer sp)) return InteractionResultHolder.success(stack);
            return new InteractionResultHolder<>(brushUse(sp, stack), stack);
        }
        InteractionResult result = sneakUse(level, player, stack);
        return new InteractionResultHolder<>(result, stack);
    }

    /** Brush click: build the brush shape where the player is looking, up to brush range away. */
    private InteractionResult brushUse(ServerPlayer sp, ItemStack tool) {
        Level level = sp.level();
        BlockHitResult hit = brushHit(sp, 1f);
        if (hit == null) {
            sp.displayClientMessage(Component.translatable("message.glyphwright.out_of_range"), true);
            return InteractionResult.FAIL;
        }
        BlockPos center = brushCenter(level, hit, shape(tool), radius(tool));
        BlockItem block = brushPalette(sp, level.getBlockState(hit.getBlockPos()), shape(tool));
        Shapes.Plan plan = brushPlan(level, sp, tool, center, block, rulesFor(sp));
        if (!submitPlan(sp, tool, plan, block)) return InteractionResult.FAIL;
        // Holding right-click re-fires every few ticks; without a pause, balls stack up towards you.
        sp.getCooldowns().addCooldown(this, BRUSH_COOLDOWN_TICKS);
        return InteractionResult.CONSUME;
    }

    /** Second copy click: read the box into the tool's clipboard. Copying is free. */
    private InteractionResult copyUse(ServerPlayer sp, ItemStack tool, BlockPos a, BlockPos b) {
        Level level = sp.level();
        // A failed copy starts over, so holding the button can't rescan a huge box every few ticks.
        tool.remove(ModDataComponents.ANCHOR.get());
        sp.getCooldowns().addCooldown(this, BRUSH_COOLDOWN_TICKS);
        int cap = GlyphwrightConfig.CLIPBOARD_MAX_BLOCKS.get();
        long volume = (long) (Math.abs(a.getX() - b.getX()) + 1) * (Math.abs(a.getY() - b.getY()) + 1)
                * (Math.abs(a.getZ() - b.getZ()) + 1);
        if (volume > Math.min(Shapes.MAX_SCAN_VOLUME, cap * 16L)) {
            sp.displayClientMessage(Component.translatable("message.glyphwright.too_far").withStyle(ChatFormatting.RED), true);
            return InteractionResult.FAIL;
        }
        if (!level.hasChunksAt(a, b)) {
            sp.displayClientMessage(Component.translatable("message.glyphwright.not_loaded").withStyle(ChatFormatting.RED), true);
            return InteractionResult.FAIL;
        }
        Clipboard clip = Clipboard.capture(level, a, b, cap);
        if (clip == null) {
            sp.displayClientMessage(Component.translatable("message.glyphwright.copy_too_big", cap).withStyle(ChatFormatting.RED), true);
            return InteractionResult.FAIL;
        }
        tool.set(ModDataComponents.CLIPBOARD.get(), clip);
        sp.displayClientMessage(Component.translatable("message.glyphwright.copied", clip.size()), true);
        return InteractionResult.CONSUME;
    }

    /** Paste or array click: place the clipboard with its origin at {@code at}. */
    private InteractionResult pasteUse(ServerPlayer sp, ItemStack tool, BlockPos at) {
        // Big arrays scan a lot; holding the button shouldn't repeat that every few ticks.
        sp.getCooldowns().addCooldown(this, BRUSH_COOLDOWN_TICKS);
        Clipboard.PastePlan plan = pastePlan(sp.level(), tool, at, sp.getDirection());
        if (plan == null) {
            sp.displayClientMessage(Component.translatable("message.glyphwright.clipboard_empty"), true);
            return InteractionResult.FAIL;
        }
        if (plan.refused()) {
            sp.displayClientMessage(Component.translatable("message.glyphwright.too_big", tier.maxBlocks())
                    .withStyle(ChatFormatting.RED), true);
            return InteractionResult.FAIL;
        }
        Component refusal = BuildEngine.submit(sp, tool, plan.placements(), sourceFor(sp), costFor(sp), rulesFor(sp));
        if (refusal != null) {
            sp.displayClientMessage(refusal.copy().withStyle(ChatFormatting.RED), true);
            return InteractionResult.FAIL;
        }
        return InteractionResult.CONSUME;
    }

    /** The paste settings on this tool. */
    public static PasteSettings pasteSettings(ItemStack tool) {
        return tool.getOrDefault(ModDataComponents.PASTE.get(), PasteSettings.DEFAULT);
    }

    /**
     * What pasting (or an array, in the direction the player faces) at {@code at} would place.
     * Shared by server and preview. Null when the clipboard is empty.
     */
    @Nullable
    public Clipboard.PastePlan pastePlan(Level level, ItemStack tool, BlockPos at, Direction facing) {
        return pastePlan(tool, at, facing, tier.maxBlocks(),
                pos -> level.isLoaded(pos) && !level.isOutsideBuildHeight(pos) && level.getBlockState(pos).canBeReplaced());
    }

    /** The same plan with your own limit and rule for which spots count as free (Design mode also avoids ghosts). */
    @Nullable
    public static Clipboard.PastePlan pastePlan(ItemStack tool, BlockPos at, Direction facing, int max,
                                                java.util.function.Predicate<BlockPos> empty) {
        Clipboard clip = tool.get(ModDataComponents.CLIPBOARD.get());
        if (clip == null || clip.size() == 0) return null;
        PasteSettings settings = pasteSettings(tool);
        boolean array = shape(tool) == ShapeMode.ARRAY;
        int count = array ? settings.count() : 1;
        BlockPos extent = clip.extent(settings.rotation(), settings.mirroring());
        Direction dir = facing.getAxis().isHorizontal() ? facing : Direction.NORTH;
        int along = dir.getAxis() == Direction.Axis.X ? extent.getX() : extent.getZ();
        BlockPos step = BlockPos.ZERO.relative(dir, along);
        List<Placement> out = new ArrayList<>();
        Shapes.Problem problem = clip.plan(at, settings.rotation(), settings.mirroring(), count, step, max, empty, out);
        return new Clipboard.PastePlan(List.copyOf(out), problem);
    }

    /** Price-check and queue a plan, telling the player why if it's refused. @return true if queued. */
    private boolean submitPlan(ServerPlayer sp, ItemStack tool, Shapes.Plan shape, @Nullable BlockItem block) {
        if (block == null && shape.layers() == null && shape.blocksNeeded() > 0) {
            sp.displayClientMessage(Component.translatable("message.glyphwright.no_block"), true);
            return false;
        }
        if (shape.refused()) {
            Component why = switch (shape.problem()) {
                case TOO_MANY_BLOCKS -> Component.translatable("message.glyphwright.too_big", tier.maxBlocks());
                case TOO_LARGE_AREA -> Component.translatable("message.glyphwright.too_far");
                default -> Component.translatable("message.glyphwright.not_loaded");
            };
            sp.displayClientMessage(why.copy().withStyle(ChatFormatting.RED), true);
            return false;
        }
        // Engine order: breaks (top-down), then swaps, then fills (bottom-up).
        List<Placement> plan = new ArrayList<>(shape.edits());
        BlockState air = Blocks.AIR.defaultBlockState();
        for (BlockPos pos : shape.remove()) plan.add(new Placement(pos, air, null, Placement.Action.REMOVE));
        if (shape.layers() != null) {
            // Terrain brush: each spot has its own layer block (grass, dirt, stone...).
            for (BlockPos pos : shape.replace()) {
                BlockState state = shape.layers().get(pos);
                if (state != null) plan.add(new Placement(pos, state, state.getBlock().asItem(), Placement.Action.REPLACE));
            }
            for (BlockPos pos : shape.positions()) {
                BlockState state = shape.layers().get(pos);
                if (state != null) plan.add(new Placement(pos, state, state.getBlock().asItem()));
            }
        } else if (block != null) {
            BlockState state = block.getBlock().defaultBlockState();
            for (BlockPos pos : shape.replace()) plan.add(new Placement(pos, state, block, Placement.Action.REPLACE));
            for (BlockPos pos : shape.positions()) plan.add(new Placement(pos, state, block));
        }
        Component refusal = BuildEngine.submit(sp, tool, plan, sourceFor(sp), costFor(sp), rulesFor(sp));
        if (refusal != null) {
            sp.displayClientMessage(refusal.copy().withStyle(ChatFormatting.RED), true);
            return false;
        }
        return true;
    }

    /** The brush radius on this tool, clamped to what the server allows. */
    public static int radius(ItemStack tool) {
        return Mth.clamp(tool.getOrDefault(ModDataComponents.BRUSH_RADIUS.get(), ModDataComponents.DEFAULT_RADIUS),
                1, GlyphwrightConfig.BRUSH_MAX_RADIUS.get());
    }

    private static final int BRUSH_COOLDOWN_TICKS = 5;

    /**
     * The block the player is looking at within brush range, or null. Same call on client and server.
     * The ray is shortened until every chunk it crosses is loaded, so a click never loads terrain.
     */
    public static @Nullable BlockHitResult brushHit(Player player, float partialTick) {
        Level level = player.level();
        Vec3 eye = player.getEyePosition(partialTick);
        Vec3 look = player.getViewVector(partialTick);
        double range = GlyphwrightConfig.BRUSH_RANGE.get();
        while (range > 4 && !level.hasChunksAt(BlockPos.containing(eye), BlockPos.containing(eye.add(look.scale(range))))) {
            range /= 2;
        }
        HitResult hit = player.pick(range, partialTick, false);
        return hit instanceof BlockHitResult block && hit.getType() == HitResult.Type.BLOCK ? block : null;
    }

    /**
     * Where a brush is centred for this hit. A ball is pushed out from the face so it rests against
     * the surface instead of swallowing it; a dome sits on the spot in front of the face.
     */
    public static BlockPos brushCenter(Level level, BlockHitResult hit, ShapeMode mode, int radius) {
        if (mode.isTerrain()) return hit.getBlockPos(); // terrain brushes work on the ground itself
        BlockPos front = targetFor(level, hit.getBlockPos(), hit.getDirection());
        return mode == ShapeMode.BALL ? front.relative(hit.getDirection(), radius) : front;
    }

    /**
     * What the brush would do around {@code center}. Shared by server and preview.
     * @param block the block it fills or paints with (null: terrain brushes only break)
     */
    public Shapes.Plan brushPlan(Level level, Player player, ItemStack tool, BlockPos center, @Nullable BlockItem block,
                                 EditRules rules) {
        ShapeMode mode = shape(tool);
        int r = radius(tool);
        BlockPos[] box = Shapes.brushBounds(mode, center, r);
        if (!level.hasChunksAt(box[0], box[1])) return Shapes.Plan.refused(Shapes.Problem.NOT_LOADED);
        if (mode == ShapeMode.TERRAIN) {
            boolean free = player.getAbilities().instabuild || tier == ToolTier.ASCENDED;
            return TerrainBrushes.plan(mode, level, center, r, tier.maxBlocks(),
                    block == null ? null : block.getBlock().defaultBlockState(), rules, terrainLower(tool),
                    state -> free || (state.getBlock().asItem() instanceof BlockItem item
                            && io.github.dvrkstvr.glyphwright.engine.source.PlayerInventorySource.countUsable(player, item) > 0));
        }
        if (mode.isTerrain()) {
            return TerrainBrushes.plan(mode, level, center, r, tier.maxBlocks(),
                    block == null ? null : block.getBlock().defaultBlockState(), rules);
        }
        return Shapes.brush(mode, center, r, tier.maxBlocks(),
                pos -> !level.isOutsideBuildHeight(pos) && level.getBlockState(pos).canBeReplaced());
    }

    private InteractionResult sneakUse(Level level, Player player, ItemStack tool) {
        if (!(player instanceof ServerPlayer sp)) return InteractionResult.SUCCESS;
        if (tool.has(ModDataComponents.ANCHOR.get())) {
            tool.remove(ModDataComponents.ANCHOR.get());
            sp.displayClientMessage(Component.translatable("message.glyphwright.anchor_cleared"), true);
        } else if (BuildEngine.undo(sp)) {
            sp.displayClientMessage(Component.translatable("message.glyphwright.undo"), true);
        } else {
            sp.displayClientMessage(Component.translatable("message.glyphwright.nothing_to_undo"), true);
        }
        return InteractionResult.CONSUME;
    }

    /** The shape this tool stack currently draws. */
    public static ShapeMode shape(ItemStack tool) {
        return tool.getOrDefault(ModDataComponents.SHAPE.get(), ShapeMode.LINE);
    }

    /**
     * Every spot this tool would fill between the start point and {@code end}, using its current shape.
     * Shared by the server (to build) and the client preview, so the ghost shows exactly what gets
     * placed and priced. Spots that already hold a solid block are left out, because the engine
     * would skip them anyway.
     */
    public Shapes.Plan plan(Level level, ItemStack tool, BlockPos anchor, BlockPos end) {
        ShapeMode mode = shape(tool);
        // Never load or generate chunks just to plan a shape.
        BlockPos[] box = Shapes.bounds(mode, anchor, end);
        if (!level.hasChunksAt(box[0], box[1])) return Shapes.Plan.refused(Shapes.Problem.NOT_LOADED);
        return Shapes.plan(mode, anchor, end, tier.maxBlocks(),
                pos -> !level.isOutsideBuildHeight(pos) && level.getBlockState(pos).canBeReplaced());
    }

    /** Terrain brush digs instead of raising. */
    public static boolean terrainLower(ItemStack tool) {
        return tool.getOrDefault(ModDataComponents.TERRAIN_LOWER.get(), false);
    }

    /**
     * Paint needs a block in the off hand (painting a surface with itself does nothing); the terrain
     * brush uses the ground's own layers, with an off-hand block as the top layer; other brushes copy.
     */
    public static @Nullable BlockItem brushPalette(Player player, BlockState clicked, ShapeMode mode) {
        if (mode == ShapeMode.PAINT || mode == ShapeMode.TERRAIN) {
            return player.getOffhandItem().getItem() instanceof BlockItem offhand ? offhand : null;
        }
        return paletteBlock(player, clicked);
    }

    /** What this player may break with the tool, and where drops go. Creative mode deletes like vanilla. */
    public EditRules rulesFor(Player player) {
        return player.getAbilities().instabuild ? new EditRules(Tiers.NETHERITE, EditRules.Drops.NONE) : tier.rules();
    }

    /** Off-hand block wins; otherwise copy the clicked block. */
    public static @Nullable BlockItem paletteBlock(Player player, BlockState clicked) {
        if (player.getOffhandItem().getItem() instanceof BlockItem offhand) return offhand;
        return clicked.getBlock().asItem() instanceof BlockItem copied ? copied : null;
    }

    /** Players in creative game mode build for free with any tier, like vanilla placement. */
    public BlockSource sourceFor(ServerPlayer player) {
        return player.getAbilities().instabuild ? CreativeSource.INSTANCE : tier.source();
    }

    public CostPolicy costFor(ServerPlayer player) {
        return player.getAbilities().instabuild ? FreeCost.INSTANCE : tier.cost();
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> tooltip, TooltipFlag flag) {
        String key = "tooltip.glyphwright." + tier.name().toLowerCase(java.util.Locale.ROOT);
        tooltip.add(Component.translatable(key).withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.glyphwright.shape", shape(stack).displayName())
                .withStyle(ChatFormatting.GOLD));
        if (shape(stack).isBrush()) {
            tooltip.add(Component.translatable("tooltip.glyphwright.radius", radius(stack)).withStyle(ChatFormatting.GOLD));
        }
        tooltip.add(Component.translatable("tooltip.glyphwright.max_blocks", tier.maxBlocks())
                .withStyle(ChatFormatting.DARK_GRAY));
        if (tier == ToolTier.EMPOWERED) {
            tooltip.add(Component.translatable("tooltip.glyphwright.energy", EnergyCost.stored(stack))
                    .withStyle(ChatFormatting.AQUA));
        }
        Clipboard clip = stack.get(ModDataComponents.CLIPBOARD.get());
        if (clip != null) {
            tooltip.add(Component.translatable("tooltip.glyphwright.clipboard", clip.size()).withStyle(ChatFormatting.GOLD));
        }
        BlockPos anchor = stack.get(ModDataComponents.ANCHOR.get());
        if (anchor != null) {
            tooltip.add(Component.translatable("tooltip.glyphwright.anchor", anchor.getX(), anchor.getY(), anchor.getZ())
                    .withStyle(ChatFormatting.DARK_AQUA));
        }
    }
}
