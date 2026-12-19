// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.dvrkstvr.glyphwright.Glyphwright;
import io.github.dvrkstvr.glyphwright.blueprint.ClientBlueprint;
import io.github.dvrkstvr.glyphwright.engine.Clipboard;
import io.github.dvrkstvr.glyphwright.engine.source.PlayerInventorySource;
import io.github.dvrkstvr.glyphwright.tool.GlyphToolItem;
import io.github.dvrkstvr.glyphwright.tool.ToolTier;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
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
 * Draws your blueprint's ghost blocks while you hold a tool or are in Design mode: pale blue when your
 * inventory covers them, orange past what you carry, red where a different real block is in the way.
 * Ghosts already built in the world are hidden.
 * The visible set is worked out a few times a second, not every frame.
 */
@EventBusSubscriber(modid = Glyphwright.MOD_ID, value = Dist.CLIENT)
public final class BlueprintRenderer {
    private static final double RANGE = 96;
    /** Nearest ghosts drawn as models; past that the far ones are skipped (they're tiny anyway). */
    private static final int MAX_DRAWN = 8_000;
    private static final float ALPHA = 0.42f;

    private record Visible(Map<BlockState, List<BlockPos>> ghosts, Map<BlockState, List<BlockPos>> unaffordable,
                           Map<BlockState, List<BlockPos>> blocked) {}

    private static Visible visible = new Visible(Map.of(), Map.of(), Map.of());
    private static int builtVersion = -1;
    private static long builtTick = Long.MIN_VALUE;
    private static Level builtLevel;

    private BlueprintRenderer() {}

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || ClientBlueprint.ghosts().isEmpty()) return;
        boolean holding = mc.player.getMainHandItem().getItem() instanceof GlyphToolItem
                || mc.player.getOffhandItem().getItem() instanceof GlyphToolItem;
        if (!holding && !ClientBlueprint.designActive()) return;

        long tick = mc.level.getGameTime() / 10;
        if (ClientBlueprint.version() != builtVersion || tick != builtTick || mc.level != builtLevel) {
            visible = collect(mc.level, mc.player);
            builtVersion = ClientBlueprint.version();
            builtTick = tick;
            builtLevel = mc.level;
        }

        Vec3 cam = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        pose.pushPose();
        pose.translate(-cam.x, -cam.y, -cam.z);
        for (Map.Entry<BlockState, List<BlockPos>> e : visible.ghosts().entrySet()) {
            if (e.getKey().getRenderShape() == RenderShape.MODEL) {
                GhostPreviewRenderer.renderGhostModels(mc, pose, buffers, e.getKey(), e.getValue(), 0.7f, 0.88f, 1f, ALPHA, 0.996f);
            }
        }
        for (Map.Entry<BlockState, List<BlockPos>> e : visible.unaffordable().entrySet()) {
            if (e.getKey().getRenderShape() == RenderShape.MODEL) {
                GhostPreviewRenderer.renderGhostModels(mc, pose, buffers, e.getKey(), e.getValue(), 1f, 0.6f, 0.5f, ALPHA, 0.996f);
            }
        }
        for (Map.Entry<BlockState, List<BlockPos>> e : visible.blocked().entrySet()) {
            if (e.getKey().getRenderShape() == RenderShape.MODEL) {
                GhostPreviewRenderer.renderGhostModels(mc, pose, buffers, e.getKey(), e.getValue(), 1f, 0.35f, 0.35f, 0.5f, 1.012f);
            }
        }
        // The ghost under the crosshair (Design mode) gets a crisp outline, like a real block would.
        float pt = mc.getTimer().getGameTimeDeltaPartialTick(true);
        DesignRaycast.Hit aim = ClientBlueprint.designActive() ? DesignRaycast.pick(mc.player, pt)
                : holding ? DesignRaycast.pick(mc.player, pt, mc.player.blockInteractionRange()) : null;
        {
            if (aim != null && aim.ghost()) {
                VertexConsumer lines = buffers.getBuffer(RenderType.lines());
                LevelRenderer.renderLineBox(pose, lines, new AABB(aim.hit().getBlockPos()).inflate(0.003), 0.1f, 0.1f, 0.15f, 0.8f);
                buffers.endBatch(RenderType.lines());
            }
        }
        pose.popPose();
    }

    /**
     * Ghosts near you, nearest first, sorted into: buildable with what you carry (pale blue), more than
     * you carry (orange, the live material check) and blocked by a different real block (red).
     */
    private static Visible collect(Level level, Player player) {
        Vec3 eye = player.position();
        boolean free = player.getAbilities().instabuild
                || player.getMainHandItem().getItem() instanceof GlyphToolItem tool && tool.tier() == ToolTier.ASCENDED;
        Map<Item, Integer> left = new HashMap<>();
        List<Map.Entry<BlockPos, BlockState>> near = new ArrayList<>();
        double range2 = RANGE * RANGE;
        for (Map.Entry<BlockPos, BlockState> e : ClientBlueprint.ghosts().entrySet()) {
            if (e.getKey().distToCenterSqr(eye) <= range2) near.add(e);
        }
        // Nearest first, so any cap (here or per block type in the model renderer) drops the far ones.
        near.sort(Comparator.comparingDouble(e -> e.getKey().distToCenterSqr(eye)));
        if (near.size() > MAX_DRAWN) near = near.subList(0, MAX_DRAWN);
        Map<BlockState, List<BlockPos>> ghosts = new LinkedHashMap<>();
        Map<BlockState, List<BlockPos>> unaffordable = new LinkedHashMap<>();
        Map<BlockState, List<BlockPos>> blocked = new LinkedHashMap<>();
        for (Map.Entry<BlockPos, BlockState> e : near) {
            BlockPos pos = e.getKey();
            BlockState ghost = e.getValue();
            if (!level.isLoaded(pos)) continue;
            BlockState real = level.getBlockState(pos);
            if (real.getBlock() == ghost.getBlock()) continue; // already built
            Map<BlockState, List<BlockPos>> into;
            if (!real.canBeReplaced()) {
                into = blocked;
            } else if (free) {
                into = ghosts;
            } else {
                Item item = Clipboard.itemFor(ghost);
                int have = item == null ? 0 : left.computeIfAbsent(item, it -> PlayerInventorySource.countUsable(player, it));
                if (have > 0) left.put(item, have - 1);
                into = have > 0 ? ghosts : unaffordable;
            }
            into.computeIfAbsent(ghost, s -> new ArrayList<>()).add(pos);
        }
        return new Visible(ghosts, unaffordable, blocked);
    }
}
