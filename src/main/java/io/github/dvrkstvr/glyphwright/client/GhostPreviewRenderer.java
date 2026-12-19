// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.dvrkstvr.glyphwright.Glyphwright;
import io.github.dvrkstvr.glyphwright.engine.Shapes;
import io.github.dvrkstvr.glyphwright.registry.ModDataComponents;
import io.github.dvrkstvr.glyphwright.tool.GlyphToolItem;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/**
 * First-pass gizmo: outlines every block the line tool would place, using the same
 * {@link Shapes} code the server builds with. Translucent ghost blocks come next.
 */
@EventBusSubscriber(modid = Glyphwright.MOD_ID, value = Dist.CLIENT)
public final class GhostPreviewRenderer {
    private GhostPreviewRenderer() {}

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;

        ItemStack held = mc.player.getMainHandItem();
        if (!(held.getItem() instanceof GlyphToolItem tool)) return;
        BlockPos anchor = held.get(ModDataComponents.ANCHOR.get());
        if (anchor == null) return;

        List<BlockPos> ghost;
        if (mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
            BlockPos end = GlyphToolItem.targetFor(mc.level, hit.getBlockPos(), hit.getDirection());
            ghost = Shapes.line(anchor, end, tool.tier().maxBlocks());
        } else {
            ghost = List.of(anchor);
        }

        PoseStack pose = event.getPoseStack();
        Vec3 cam = event.getCamera().getPosition();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());

        pose.pushPose();
        pose.translate(-cam.x, -cam.y, -cam.z);
        for (BlockPos pos : ghost) {
            boolean isAnchor = pos.equals(anchor);
            LevelRenderer.renderLineBox(pose, lines, new AABB(pos).deflate(0.002),
                    isAnchor ? 1f : 0.35f, isAnchor ? 0.8f : 0.85f, 1f, 0.9f);
        }
        pose.popPose();
        buffers.endBatch(RenderType.lines());
    }
}
