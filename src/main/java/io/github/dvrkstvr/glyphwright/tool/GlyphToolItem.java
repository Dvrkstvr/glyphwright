// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.tool;

import io.github.dvrkstvr.glyphwright.engine.BuildEngine;
import io.github.dvrkstvr.glyphwright.engine.Placement;
import io.github.dvrkstvr.glyphwright.engine.ShapeMode;
import io.github.dvrkstvr.glyphwright.engine.Shapes;
import io.github.dvrkstvr.glyphwright.engine.cost.CostPolicy;
import io.github.dvrkstvr.glyphwright.engine.cost.EnergyCost;
import io.github.dvrkstvr.glyphwright.engine.cost.FreeCost;
import io.github.dvrkstvr.glyphwright.engine.source.BlockSource;
import io.github.dvrkstvr.glyphwright.engine.source.CreativeSource;
import io.github.dvrkstvr.glyphwright.registry.ModDataComponents;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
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
        BlockPos target = targetFor(ctx.getLevel(), ctx.getClickedPos(), ctx.getClickedFace());
        BlockPos anchor = tool.get(ModDataComponents.ANCHOR.get());
        if (anchor == null) {
            tool.set(ModDataComponents.ANCHOR.get(), target);
            sp.displayClientMessage(Component.translatable("message.glyphwright.anchor_set"), true);
            return InteractionResult.CONSUME;
        }

        BlockItem block = paletteBlock(sp, ctx.getLevel().getBlockState(ctx.getClickedPos()));
        if (block == null) {
            sp.displayClientMessage(Component.translatable("message.glyphwright.no_block"), true);
            return InteractionResult.FAIL;
        }
        Shapes.Plan shape = plan(ctx.getLevel(), tool, anchor, target);
        if (shape.refused()) {
            Component why = switch (shape.problem()) {
                case TOO_MANY_BLOCKS -> Component.translatable("message.glyphwright.too_big", tier.maxBlocks());
                case TOO_LARGE_AREA -> Component.translatable("message.glyphwright.too_far");
                default -> Component.translatable("message.glyphwright.not_loaded");
            };
            sp.displayClientMessage(why.copy().withStyle(ChatFormatting.RED), true);
            return InteractionResult.FAIL;
        }
        BlockState state = block.getBlock().defaultBlockState();
        List<Placement> plan = shape.positions().stream()
                .map(pos -> new Placement(pos, state, block))
                .toList();

        Component refusal = BuildEngine.submit(sp, tool, plan, sourceFor(sp), costFor(sp));
        if (refusal != null) {
            sp.displayClientMessage(refusal.copy().withStyle(ChatFormatting.RED), true);
            return InteractionResult.FAIL;
        }
        tool.remove(ModDataComponents.ANCHOR.get());
        return InteractionResult.CONSUME;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!player.isShiftKeyDown()) return InteractionResultHolder.pass(stack);
        InteractionResult result = sneakUse(level, player, stack);
        return new InteractionResultHolder<>(result, stack);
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

    /** Off-hand block wins; otherwise copy the clicked block. */
    public static @Nullable BlockItem paletteBlock(Player player, BlockState clicked) {
        if (player.getOffhandItem().getItem() instanceof BlockItem offhand) return offhand;
        return clicked.getBlock().asItem() instanceof BlockItem copied ? copied : null;
    }

    /** Players in creative game mode build for free with any tier, like vanilla placement. */
    private BlockSource sourceFor(ServerPlayer player) {
        return player.getAbilities().instabuild ? CreativeSource.INSTANCE : tier.source();
    }

    private CostPolicy costFor(ServerPlayer player) {
        return player.getAbilities().instabuild ? FreeCost.INSTANCE : tier.cost();
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> tooltip, TooltipFlag flag) {
        String key = "tooltip.glyphwright." + tier.name().toLowerCase(java.util.Locale.ROOT);
        tooltip.add(Component.translatable(key).withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.glyphwright.shape", shape(stack).displayName())
                .withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.translatable("tooltip.glyphwright.max_blocks", tier.maxBlocks())
                .withStyle(ChatFormatting.DARK_GRAY));
        if (tier == ToolTier.ARCANE) {
            tooltip.add(Component.translatable("tooltip.glyphwright.energy", EnergyCost.stored(stack))
                    .withStyle(ChatFormatting.AQUA));
        }
        BlockPos anchor = stack.get(ModDataComponents.ANCHOR.get());
        if (anchor != null) {
            tooltip.add(Component.translatable("tooltip.glyphwright.anchor", anchor.getX(), anchor.getY(), anchor.getZ())
                    .withStyle(ChatFormatting.DARK_AQUA));
        }
    }
}
