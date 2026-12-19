// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.client;

import io.github.dvrkstvr.glyphwright.Glyphwright;
import io.github.dvrkstvr.glyphwright.blueprint.ClientBlueprint;
import io.github.dvrkstvr.glyphwright.network.DesignActionPayload;
import io.github.dvrkstvr.glyphwright.tool.GlyphToolItem;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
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
        if (mc.player == null || !ClientBlueprint.designActive()) return;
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

    /** Don't outline the real block behind a ghost you're aiming at; the ghost gets its own outline. */
    @SubscribeEvent
    public static void onHighlight(RenderHighlightEvent.Block event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !ClientBlueprint.designActive()) return;
        DesignRaycast.Hit aim = DesignRaycast.pick(mc.player, mc.getTimer().getGameTimeDeltaPartialTick(true));
        if (aim != null && aim.ghost()) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        ClientBlueprint.reset();
    }
}
