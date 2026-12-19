// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.client;

import io.github.dvrkstvr.glyphwright.Glyphwright;
import io.github.dvrkstvr.glyphwright.blueprint.BlueprintBuilder;
import io.github.dvrkstvr.glyphwright.blueprint.ClientBlueprint;
import io.github.dvrkstvr.glyphwright.network.BuildGhostPayload;
import io.github.dvrkstvr.glyphwright.network.DesignActionPayload;
import io.github.dvrkstvr.glyphwright.tool.GlyphToolItem;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RenderHighlightEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * In Design mode every mouse click goes to the blueprint instead of the world:
 * right-click places ghosts, left-click removes the ghost you aim at, middle-click picks a block.
 */
@EventBusSubscriber(modid = Glyphwright.MOD_ID, value = Dist.CLIENT)
public final class DesignInputHandler {
    /** Holding left-click fires every tick; only a fresh press removes a ghost. */
    private static long lastAttackTick = Long.MIN_VALUE;

    private DesignInputHandler() {}

    @SubscribeEvent
    public static void onClick(InputEvent.InteractionKeyMappingTriggered event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        if (!ClientBlueprint.designActive()) {
            buildClick(mc, event);
            return;
        }
        // The real world is off limits while designing: swallow every click, tool or not.
        event.setCanceled(true);
        event.setSwingHand(false);
        if (event.getHand() != InteractionHand.MAIN_HAND) return;
        if (!(mc.player.getMainHandItem().getItem() instanceof GlyphToolItem)) return;
        DesignRaycast.Hit aim = DesignRaycast.pick(mc.player, 1f);
        if (aim == null) return;
        int action;
        if (event.isPickBlock()) action = DesignActionPayload.PICK;
        else if (event.isAttack()) {
            long now = mc.level.getGameTime();
            boolean held = now - lastAttackTick <= 1 && now >= lastAttackTick;
            lastAttackTick = now;
            if (held || !aim.ghost()) return;
            action = DesignActionPayload.REMOVE;
        } else action = DesignActionPayload.USE;
        PacketDistributor.sendToServer(DesignActionPayload.of(action, aim.hit().getBlockPos(),
                aim.hit().getDirection(), aim.hit().getLocation()));
        event.setSwingHand(action != DesignActionPayload.PICK);
    }

    /** Build mode: right-clicking a ghost you can reach builds it (sneak keeps the tool's own sneak actions). */
    private static void buildClick(Minecraft mc, InputEvent.InteractionKeyMappingTriggered event) {
        if (!event.isUseItem() || event.getHand() != InteractionHand.MAIN_HAND || mc.player.isShiftKeyDown()) return;
        if (!(mc.player.getMainHandItem().getItem() instanceof GlyphToolItem) || ClientBlueprint.ghosts().isEmpty()) return;
        DesignRaycast.Hit aim = DesignRaycast.pick(mc.player, 1f, mc.player.blockInteractionRange());
        if (aim == null || !aim.ghost()) return;
        BlockPos pos = aim.hit().getBlockPos();
        BlockState ghost = ClientBlueprint.get(pos);
        if (ghost == null || !BlueprintBuilder.unbuilt(mc.level, pos, ghost)) return;
        PacketDistributor.sendToServer(new BuildGhostPayload(pos));
        event.setCanceled(true);
        event.setSwingHand(true);
    }

    /** Don't outline the real block behind a ghost you're aiming at; the ghost gets its own outline. */
    @SubscribeEvent
    public static void onHighlight(RenderHighlightEvent.Block event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || ClientBlueprint.ghosts().isEmpty()) return;
        float pt = mc.getTimer().getGameTimeDeltaPartialTick(true);
        DesignRaycast.Hit aim = ClientBlueprint.designActive()
                ? DesignRaycast.pick(mc.player, pt)
                : mc.player.getMainHandItem().getItem() instanceof GlyphToolItem
                        ? DesignRaycast.pick(mc.player, pt, mc.player.blockInteractionRange()) : null;
        if (aim != null && aim.ghost()) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        ClientBlueprint.reset();
    }
}
