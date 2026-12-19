// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.dvrkstvr.glyphwright.Glyphwright;
import io.github.dvrkstvr.glyphwright.engine.ShapeMode;
import io.github.dvrkstvr.glyphwright.engine.Shapes;
import io.github.dvrkstvr.glyphwright.engine.source.PlayerInventorySource;
import io.github.dvrkstvr.glyphwright.registry.ModDataComponents;
import io.github.dvrkstvr.glyphwright.tool.GlyphToolItem;
import io.github.dvrkstvr.glyphwright.tool.ToolTier;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/**
 * Draws the planned build as translucent "ghost" blocks of the block you will place, using the
 * same plan the server builds from. If your inventory lacks the blocks for the whole build, the ghosts turn red.
 * (Hunger, XP and FE costs are not previewed yet.)
 */
@EventBusSubscriber(modid = Glyphwright.MOD_ID, value = Dist.CLIENT)
public final class GhostPreviewRenderer {
    /** Past this many ghosts only outlines are drawn, to keep the frame rate sane. */
    private static final int MAX_MODEL_GHOSTS = 4096;
    private static final int MAX_OUTLINED_GHOSTS = 256;
    private static final float GHOST_ALPHA = 0.5f;
    /** Shrink each ghost a hair so its faces don't z-fight with neighbouring real blocks. */
    private static final float GHOST_SCALE = 0.998f;

    private GhostPreviewRenderer() {}

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) return;

        ItemStack held = player.getMainHandItem();
        if (!(held.getItem() instanceof GlyphToolItem tool)) return;
        BlockPos anchor = held.get(ModDataComponents.ANCHOR.get());
        if (anchor == null) return;

        BlockState clicked = null;
        BlockPos end = anchor;
        if (mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
            clicked = mc.level.getBlockState(hit.getBlockPos());
            end = GlyphToolItem.targetFor(mc.level, hit.getBlockPos(), hit.getDirection());
        }
        Shapes.Plan plan = cachedPlan(mc, tool, held, anchor, end);
        BlockPos corner = Shapes.effectiveEnd(GlyphToolItem.shape(held), anchor, end);
        List<BlockPos> ghosts = plan.positions();

        // Same palette rule as the server: off-hand block, else the block you are looking at.
        BlockItem block = clicked != null
                ? GlyphToolItem.paletteBlock(player, clicked)
                : player.getOffhandItem().getItem() instanceof BlockItem offhand ? offhand : null;
        BlockState state = block != null ? block.getBlock().defaultBlockState() : null;

        int affordable;
        if (block == null) {
            affordable = 0;
        } else if (player.getAbilities().instabuild || tool.tier() == ToolTier.CREATIVE) {
            affordable = Integer.MAX_VALUE;
        } else {
            affordable = PlayerInventorySource.countUsable(player, block);
        }

        PoseStack pose = event.getPoseStack();
        if (plan.tooBig()) {
            renderTooBig(mc, pose, event.getCamera().getPosition(), anchor, corner);
            return;
        }
        Vec3 cam = event.getCamera().getPosition();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();

        pose.pushPose();
        pose.translate(-cam.x, -cam.y, -cam.z);

        // The server refuses the whole build if any block is missing, so it's all red or all white.
        boolean missing = affordable < ghosts.size();
        if (state != null && state.getRenderShape() == RenderShape.MODEL) {
            renderGhostModels(mc, pose, buffers, state, ghosts, missing);
        }

        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        float br = missing ? 1f : 0.35f, bg = missing ? 0.25f : 0.85f, bb = missing ? 0.25f : 1f;
        if (GlyphToolItem.shape(held) != ShapeMode.LINE) {
            LevelRenderer.renderLineBox(pose, lines, bounds(anchor, corner).inflate(0.004), br, bg, bb, 0.9f);
        }
        // Per-block outlines help on small builds but turn into noise (and cost frames) on big ones.
        if (ghosts.size() <= MAX_OUTLINED_GHOSTS) for (BlockPos pos : ghosts) {
            boolean isAnchor = pos.equals(anchor);
            float r = missing ? 1f : isAnchor ? 1f : 0.35f;
            float g = missing ? 0.25f : 0.85f;
            float b = missing ? 0.25f : 1f;
            LevelRenderer.renderLineBox(pose, lines, new AABB(pos).inflate(0.002), r, g, b, isAnchor ? 0.9f : 0.5f);
        }
        if (ghosts.isEmpty()) {
            LevelRenderer.renderLineBox(pose, lines, new AABB(anchor).deflate(0.002), 1f, 0.8f, 1f, 0.9f);
        }

        pose.popPose();
        buffers.endBatch(RenderType.lines());
    }

    /** The shape is over the tool's limit: just outline its bounds in red. */
    private static void renderTooBig(Minecraft mc, PoseStack pose, Vec3 cam, BlockPos anchor, BlockPos end) {
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        pose.pushPose();
        pose.translate(-cam.x, -cam.y, -cam.z);
        LevelRenderer.renderLineBox(pose, buffers.getBuffer(RenderType.lines()), bounds(anchor, end).inflate(0.004),
                1f, 0.2f, 0.2f, 1f);
        pose.popPose();
        buffers.endBatch(RenderType.lines());
    }

    /** The block-aligned box spanning both corners. */
    private static AABB bounds(BlockPos a, BlockPos b) {
        return new AABB(Math.min(a.getX(), b.getX()), Math.min(a.getY(), b.getY()), Math.min(a.getZ(), b.getZ()),
                Math.max(a.getX(), b.getX()) + 1, Math.max(a.getY(), b.getY()) + 1, Math.max(a.getZ(), b.getZ()) + 1);
    }

    private record PlanKey(BlockPos anchor, BlockPos end, ShapeMode shape, int max, long tick) {}

    private static PlanKey lastKey;
    private static Shapes.Plan lastPlan;

    /**
     * Planning a big box reads many block states, so reuse the plan while nothing that shapes it
     * changed, and refresh it a few times a second to pick up blocks placed or broken nearby.
     */
    private static Shapes.Plan cachedPlan(Minecraft mc, GlyphToolItem tool, ItemStack held, BlockPos anchor, BlockPos end) {
        PlanKey key = new PlanKey(anchor, end, GlyphToolItem.shape(held), tool.tier().maxBlocks(),
                mc.level.getGameTime() / 5);
        if (!key.equals(lastKey)) {
            lastPlan = tool.plan(mc.level, held, anchor, end);
            lastKey = key;
        }
        return lastPlan;
    }

    private static void renderGhostModels(Minecraft mc, PoseStack pose, MultiBufferSource.BufferSource buffers,
                                          BlockState state, List<BlockPos> ghosts, boolean missing) {
        BlockRenderDispatcher dispatcher = mc.getBlockRenderer();
        BakedModel model = dispatcher.getBlockModel(state);
        RenderType type = Sheets.translucentCullBlockSheet();
        VertexConsumer base = buffers.getBuffer(type);
        TintedVertexConsumer consumer = missing
                ? new TintedVertexConsumer(base, 1f, 0.3f, 0.3f, GHOST_ALPHA)
                : new TintedVertexConsumer(base, 1f, 1f, 1f, GHOST_ALPHA);

        int count = Math.min(ghosts.size(), MAX_MODEL_GHOSTS);
        for (int i = 0; i < count; i++) {
            BlockPos pos = ghosts.get(i);
            // Biome tint (grass, leaves, water) only applies to tinted quads; the renderer handles that.
            int color = mc.getBlockColors().getColor(state, mc.level, pos, 0);
            float r = color == -1 ? 1f : ((color >> 16) & 0xFF) / 255f;
            float g = color == -1 ? 1f : ((color >> 8) & 0xFF) / 255f;
            float b = color == -1 ? 1f : (color & 0xFF) / 255f;

            pose.pushPose();
            pose.translate(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
            pose.scale(GHOST_SCALE, GHOST_SCALE, GHOST_SCALE);
            pose.translate(-0.5, -0.5, -0.5);
            dispatcher.getModelRenderer().renderModel(pose.last(), consumer,
                    state, model, r, g, b, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
            pose.popPose();
        }
        buffers.endBatch(type);
    }
}
