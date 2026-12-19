// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.dvrkstvr.glyphwright.Glyphwright;
import io.github.dvrkstvr.glyphwright.blueprint.BlueprintBuilder;
import io.github.dvrkstvr.glyphwright.engine.ShapeMode;
import io.github.dvrkstvr.glyphwright.engine.Shapes;
import io.github.dvrkstvr.glyphwright.tool.GlyphToolItem;
import io.github.dvrkstvr.glyphwright.engine.Placement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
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
    private static final float SWAP_SCALE = 1.01f;

    private GhostPreviewRenderer() {}

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        Minecraft mc = Minecraft.getInstance();
        ToolPreview preview = ToolPreview.current(mc);
        if (preview == null) return;
        if (preview.build() != null) {
            renderBuild(mc, event, preview.build());
            return;
        }
        if (preview.design() && preview.shape() == ShapeMode.MOVE) {
            if (preview.plan() != null) renderMove(mc, event, preview);
            return;
        }
        if (preview.paste() != null || (preview.shape() == ShapeMode.COPY && preview.boxMin() != null)) {
            renderClipboard(mc, event, preview);
            return;
        }
        if (preview.plan() == null) {
            // Design mode, first corner not set yet: mark the spot it would go.
            if (preview.design() && preview.boxMin() != null) outline(mc, event, preview.boxMin(), 0.45f, 0.85f, 1f);
            return;
        }

        BlockPos anchor = preview.anchor();
        BlockPos end = preview.end();
        Shapes.Plan plan = preview.plan();
        ItemStack held = preview.held();
        AABB box = AABB.encapsulatingFullBlocks(preview.boxMin(), preview.boxMax()).inflate(0.004);
        // Fills and swaps both show the new block; swaps are drawn a touch larger so they sit over the old block.
        List<BlockPos> ghosts = plan.positions();
        List<BlockPos> swaps = plan.replace();
        BlockState state = preview.state() != null ? preview.state()
                : preview.block() != null ? preview.block().getBlock().defaultBlockState() : null;
        int affordable = preview.affordable();

        PoseStack pose = event.getPoseStack();
        if (plan.refused()) {
            renderTooBig(mc, pose, event.getCamera().getPosition(), box);
            return;
        }
        Vec3 cam = event.getCamera().getPosition();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();

        pose.pushPose();
        pose.translate(-cam.x, -cam.y, -cam.z);

        // The server refuses the whole build if any block is missing, so it's all red or all white.
        boolean missing = preview.missingBlocks();
        if (plan.layers() != null) {
            // Terrain brush: draw each layer (grass, dirt, stone...) with its own block.
            for (var e : byState(ghosts, plan.layers()).entrySet()) {
                if (e.getKey().getRenderShape() == RenderShape.MODEL) renderGhostModels(mc, pose, buffers, e.getKey(), e.getValue(), missing, GHOST_SCALE);
            }
            for (var e : byState(swaps, plan.layers()).entrySet()) {
                if (e.getKey().getRenderShape() == RenderShape.MODEL) renderGhostModels(mc, pose, buffers, e.getKey(), e.getValue(), missing, SWAP_SCALE);
            }
        } else if (state != null && state.getRenderShape() == RenderShape.MODEL) {
            renderGhostModels(mc, pose, buffers, state, ghosts, missing, GHOST_SCALE);
            renderGhostModels(mc, pose, buffers, state, swaps, missing, SWAP_SCALE);
        }

        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        float br = missing ? 1f : 0.35f, bg = missing ? 0.25f : 0.85f, bb = missing ? 0.25f : 1f;
        if (preview.shape() != ShapeMode.LINE) {
            LevelRenderer.renderLineBox(pose, lines, box, br, bg, bb, 0.9f);
        }
        // Per-block outlines help on small builds but turn into noise (and cost frames) on big ones.
        if (ghosts.size() <= MAX_OUTLINED_GHOSTS) for (BlockPos pos : ghosts) {
            boolean isAnchor = pos.equals(anchor);
            float r = missing ? 1f : isAnchor ? 1f : 0.35f;
            float g = missing ? 0.25f : 0.85f;
            float b = missing ? 0.25f : 1f;
            LevelRenderer.renderLineBox(pose, lines, new AABB(pos).inflate(0.002), r, g, b, isAnchor ? 0.9f : 0.5f);
        }
        // Blocks that will be broken: orange outlines.
        if (plan.remove().size() <= MAX_OUTLINED_GHOSTS * 4) for (BlockPos pos : plan.remove()) {
            LevelRenderer.renderLineBox(pose, lines, new AABB(pos).inflate(0.004), 1f, 0.55f, 0.1f, 0.8f);
        }
        if (ghosts.isEmpty() && anchor != null) {
            LevelRenderer.renderLineBox(pose, lines, new AABB(anchor).deflate(0.002), 1f, 0.8f, 1f, 0.9f);
        }

        pose.popPose();
        buffers.endBatch(RenderType.lines());
    }

    /** Copy: a cyan selection box. Paste / array: ghosts of every block, each in its own block type. */
    private static void renderClipboard(Minecraft mc, RenderLevelStageEvent event, ToolPreview preview) {
        PoseStack pose = event.getPoseStack();
        Vec3 cam = event.getCamera().getPosition();
        AABB box = AABB.encapsulatingFullBlocks(preview.boxMin(), preview.boxMax()).inflate(0.004);
        if (preview.paste() != null && preview.paste().refused()) {
            renderTooBig(mc, pose, cam, box);
            return;
        }
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        pose.pushPose();
        pose.translate(-cam.x, -cam.y, -cam.z);
        boolean missing = preview.missingBlocks();
        if (preview.paste() != null) {
            Map<BlockState, List<BlockPos>> byState = new LinkedHashMap<>();
            for (Placement p : preview.paste().placements()) {
                byState.computeIfAbsent(p.state(), k -> new ArrayList<>()).add(p.pos());
            }
            for (Map.Entry<BlockState, List<BlockPos>> e : byState.entrySet()) {
                if (e.getKey().getRenderShape() == RenderShape.MODEL) {
                    renderGhostModels(mc, pose, buffers, e.getKey(), e.getValue(), missing, GHOST_SCALE);
                }
            }
        }
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        if (preview.paste() == null) {
            LevelRenderer.renderLineBox(pose, lines, box, 0.2f, 0.9f, 0.9f, 1f); // copy selection
        } else {
            LevelRenderer.renderLineBox(pose, lines, box, missing ? 1f : 0.35f, missing ? 0.25f : 0.85f,
                    missing ? 0.25f : 1f, 0.9f);
        }
        pose.popPose();
        buffers.endBatch(RenderType.lines());
    }

    /** The shape is over the tool's limit: just outline its bounds in red. */
    private static void renderTooBig(Minecraft mc, PoseStack pose, Vec3 cam, AABB box) {
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        pose.pushPose();
        pose.translate(-cam.x, -cam.y, -cam.z);
        LevelRenderer.renderLineBox(pose, buffers.getBuffer(RenderType.lines()), box,
                1f, 0.2f, 0.2f, 1f);
        pose.popPose();
        buffers.endBatch(RenderType.lines());
    }

    /** The block-aligned box spanning both corners. */
    private static AABB bounds(BlockPos a, BlockPos b) {
        return AABB.encapsulatingFullBlocks(a, b);
    }

    /** Build mode: outline the ghosts a click would build (green) and the joined ones you can't afford (red). */
    private static void renderBuild(Minecraft mc, RenderLevelStageEvent event, BlueprintBuilder.Plan build) {
        Vec3 cam = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        pose.pushPose();
        pose.translate(-cam.x, -cam.y, -cam.z);
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        int n = 0;
        for (Placement p : build.placements()) {
            if (n++ >= MAX_OUTLINED_GHOSTS * 2) break;
            LevelRenderer.renderLineBox(pose, lines, new AABB(p.pos()).inflate(0.006), 0.4f, 1f, 0.55f, 0.85f);
        }
        pose.popPose();
        buffers.endBatch(RenderType.lines());
    }

    /** Move: outline the ghost structure a click would pick up (gold), or its bounds in red if it's too big. */
    private static void renderMove(Minecraft mc, RenderLevelStageEvent event, ToolPreview preview) {
        Vec3 cam = event.getCamera().getPosition();
        AABB box = AABB.encapsulatingFullBlocks(preview.boxMin(), preview.boxMax()).inflate(0.006);
        if (preview.plan().refused()) {
            renderTooBig(mc, event.getPoseStack(), cam, box);
            return;
        }
        PoseStack pose = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        pose.pushPose();
        pose.translate(-cam.x, -cam.y, -cam.z);
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        LevelRenderer.renderLineBox(pose, lines, box, 1f, 0.8f, 0.2f, 1f);
        int n = 0;
        for (BlockPos p : preview.plan().positions()) {
            if (n++ >= MAX_OUTLINED_GHOSTS * 4) break;
            LevelRenderer.renderLineBox(pose, lines, new AABB(p).inflate(0.004), 1f, 0.85f, 0.3f, 0.6f);
        }
        pose.popPose();
        buffers.endBatch(RenderType.lines());
    }

    private static void outline(Minecraft mc, RenderLevelStageEvent event, BlockPos pos, float r, float g, float b) {
        Vec3 cam = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        pose.pushPose();
        pose.translate(-cam.x, -cam.y, -cam.z);
        LevelRenderer.renderLineBox(pose, buffers.getBuffer(RenderType.lines()), new AABB(pos).inflate(0.004), r, g, b, 0.9f);
        pose.popPose();
        buffers.endBatch(RenderType.lines());
    }

    private static void renderGhostModels(Minecraft mc, PoseStack pose, MultiBufferSource.BufferSource buffers,
                                          BlockState state, List<BlockPos> ghosts, boolean missing, float scale) {
        if (missing) renderGhostModels(mc, pose, buffers, state, ghosts, 1f, 0.3f, 0.3f, GHOST_ALPHA, scale);
        else renderGhostModels(mc, pose, buffers, state, ghosts, 1f, 1f, 1f, GHOST_ALPHA, scale);
    }

    /** Groups spots by their layer block, so each block's model is drawn in one pass. */
    private static java.util.Map<BlockState, List<BlockPos>> byState(List<BlockPos> spots, java.util.Map<BlockPos, BlockState> layers) {
        java.util.Map<BlockState, List<BlockPos>> out = new java.util.LinkedHashMap<>();
        for (BlockPos p : spots) {
            BlockState s = layers.get(p);
            if (s != null) out.computeIfAbsent(s, k -> new java.util.ArrayList<>()).add(p);
        }
        return out;
    }

    /** Draw {@code state}'s model at each position, tinted and see-through. Shared with the blueprint renderer. */
    static void renderGhostModels(Minecraft mc, PoseStack pose, MultiBufferSource.BufferSource buffers,
                                  BlockState state, List<BlockPos> ghosts, float tr, float tg, float tb, float alpha,
                                  float scale) {
        if (ghosts.isEmpty()) return;
        BlockRenderDispatcher dispatcher = mc.getBlockRenderer();
        BakedModel model = dispatcher.getBlockModel(state);
        RenderType type = Sheets.translucentCullBlockSheet();
        VertexConsumer base = buffers.getBuffer(type);
        TintedVertexConsumer consumer = new TintedVertexConsumer(base, tr, tg, tb, alpha);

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
            pose.scale(scale, scale, scale);
            pose.translate(-0.5, -0.5, -0.5);
            dispatcher.getModelRenderer().renderModel(pose.last(), consumer,
                    state, model, r, g, b, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
            pose.popPose();
        }
        buffers.endBatch(type);
    }
}
