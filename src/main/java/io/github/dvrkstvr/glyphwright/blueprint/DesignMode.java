// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.blueprint;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.github.dvrkstvr.glyphwright.GlyphwrightConfig;
import io.github.dvrkstvr.glyphwright.engine.Clipboard;
import io.github.dvrkstvr.glyphwright.engine.PasteSettings;
import io.github.dvrkstvr.glyphwright.engine.Placement;
import io.github.dvrkstvr.glyphwright.engine.ShapeMode;
import io.github.dvrkstvr.glyphwright.engine.Shapes;
import io.github.dvrkstvr.glyphwright.network.BlueprintSyncPayload;
import io.github.dvrkstvr.glyphwright.network.DesignActionPayload;
import io.github.dvrkstvr.glyphwright.network.DesignStatusPayload;
import io.github.dvrkstvr.glyphwright.registry.ModAttachments;
import io.github.dvrkstvr.glyphwright.registry.ModDataComponents;
import io.github.dvrkstvr.glyphwright.tool.GlyphToolItem;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.ICancellableEvent;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.EntityTravelToDimensionEvent;
import net.neoforged.neoforge.event.entity.item.ItemTossEvent;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.entity.player.PlayerXpEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

/**
 * Design mode: fly around within a set distance of where you started and place free ghost blocks
 * into your blueprint. While designing you can't touch the real world (no breaking, using, picking
 * up, attacking, taking damage or changing dimension), and leaving puts you back where you began,
 * so the flight can't be used to reach anything.
 */
public final class DesignMode {
    /** How far Design mode clicks reach (the client ray-traces this far). */
    public static final double REACH = 16;
    private static final int UNDO_STEPS = 32;
    /** At most this many sparkles per click, so a big paste doesn't flood the particle engine. */
    private static final int MAX_SPARKLES = 24;

    private record Change(BlockPos pos, @Nullable BlockState before) {}

    private record UndoStep(ResourceKey<Level> dimension, List<Change> changes) {}

    private static final Map<UUID, Deque<UndoStep>> UNDO = new HashMap<>();
    /** Last spot inside the leash, to pull back to (never into a wall you didn't pass). */
    private static final Map<UUID, Vec3> LAST_INSIDE = new HashMap<>();
    /** Game time of each player's last Design action / toggle, to keep a modded client from spamming work. */
    private static final Map<UUID, Long> LAST_ACTION = new HashMap<>();
    private static final Map<UUID, Long> LAST_TOGGLE = new HashMap<>();
    private static final int USE_INTERVAL = 3;
    private static final int TOGGLE_INTERVAL = 20;
    /** Blocks per sync packet; well under the 1 MiB payload limit even with 10-byte positions. */
    private static final int SYNC_CHUNK = 16_384;

    private DesignMode() {}

    public static void registerEvents(IEventBus bus) {
        bus.addListener(PlayerTickEvent.Post.class, e -> {
            if (e.getEntity() instanceof ServerPlayer sp) tick(sp);
        });
        bus.addListener(PlayerEvent.PlayerLoggedInEvent.class, e -> {
            if (!(e.getEntity() instanceof ServerPlayer sp)) return;
            // A crash or disconnect while designing: put them back first.
            if (state(sp).active()) exit(sp, true);
            sync(sp);
        });
        bus.addListener(PlayerEvent.PlayerLoggedOutEvent.class, e -> {
            if (e.getEntity() instanceof ServerPlayer sp && state(sp).active()) exit(sp, true);
            UUID id = e.getEntity().getUUID();
            UNDO.remove(id);
            LAST_INSIDE.remove(id);
            LAST_ACTION.remove(id);
            LAST_TOGGLE.remove(id);
            BlueprintBuilder.forget(id);
        });
        bus.addListener(PlayerEvent.PlayerChangedDimensionEvent.class, e -> {
            if (e.getEntity() instanceof ServerPlayer sp) sync(sp);
        });
        bus.addListener(PlayerEvent.PlayerRespawnEvent.class, e -> {
            if (e.getEntity() instanceof ServerPlayer sp) sync(sp);
        });
        // Lowest priority and skipped if cancelled: a totem-like mod that saves you keeps you designing.
        bus.addListener(EventPriority.LOWEST, false, LivingDeathEvent.class, e -> {
            if (e.getEntity() instanceof ServerPlayer sp && state(sp).active()) exit(sp, false);
        });
        bus.addListener(PlayerEvent.PlayerChangeGameModeEvent.class, e -> {
            if (e.getEntity() instanceof ServerPlayer sp && state(sp).active()) exit(sp, true);
        });
        bus.addListener(EntityTravelToDimensionEvent.class, e -> {
            if (e.getEntity() instanceof Player p && isActive(p)) e.setCanceled(true);
        });

        // Hands off the real world while designing (both sides, so nothing flickers client-side).
        bus.addListener(PlayerInteractEvent.RightClickBlock.class, DesignMode::cancelIfDesigning);
        bus.addListener(PlayerInteractEvent.RightClickItem.class, DesignMode::cancelIfDesigning);
        bus.addListener(PlayerInteractEvent.LeftClickBlock.class, DesignMode::cancelIfDesigning);
        bus.addListener(PlayerInteractEvent.EntityInteract.class, DesignMode::cancelIfDesigning);
        bus.addListener(PlayerInteractEvent.EntityInteractSpecific.class, DesignMode::cancelIfDesigning);
        bus.addListener(AttackEntityEvent.class, e -> {
            if (isActive(e.getEntity())) e.setCanceled(true);
        });
        bus.addListener(BlockEvent.BreakEvent.class, e -> {
            if (isActive(e.getPlayer())) e.setCanceled(true);
        });
        bus.addListener(BlockEvent.EntityPlaceEvent.class, e -> {
            if (e.getEntity() instanceof Player p && isActive(p)) e.setCanceled(true);
        });
        bus.addListener(ItemEntityPickupEvent.Pre.class, e -> {
            if (isActive(e.getPlayer())) e.setCanPickup(TriState.FALSE);
        });
        bus.addListener(PlayerXpEvent.PickupXp.class, e -> {
            if (isActive(e.getEntity())) e.setCanceled(true);
        });
        bus.addListener(LivingIncomingDamageEvent.class, e -> {
            if (e.getEntity() instanceof Player p && isActive(p)
                    && !e.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) e.setCanceled(true);
        });
        bus.addListener(LivingChangeTargetEvent.class, e -> {
            if (e.getNewAboutToBeSetTarget() instanceof Player p && isActive(p)) e.setCanceled(true);
        });
        bus.addListener(ItemTossEvent.class, e -> {
            // Dropping things far from home would park them out of reach: keep them in the inventory.
            if (!isActive(e.getPlayer())) return;
            ItemStack rest = e.getEntity().getItem().copy();
            e.getPlayer().getInventory().add(rest);
            if (rest.isEmpty()) e.setCanceled(true);
            else e.getEntity().setItem(rest);
        });
        bus.addListener(RegisterCommandsEvent.class, e -> registerCommands(e.getDispatcher()));
    }

    private static void cancelIfDesigning(PlayerInteractEvent event) {
        if (isActive(event.getEntity()) && event instanceof ICancellableEvent cancellable) cancellable.setCanceled(true);
    }

    // ---------------------------------------------------------------- state

    private static DesignState state(ServerPlayer sp) {
        // hasData first: getData would attach (and save) an empty state on every player that ever ticks.
        return sp.hasData(ModAttachments.DESIGN.get()) ? sp.getData(ModAttachments.DESIGN.get()) : DesignState.NONE;
    }

    /** Whether this player is designing. Works on both sides (the client only knows about itself). */
    public static boolean isActive(Player player) {
        if (player.level().isClientSide()) return player.isLocalPlayer() && ClientBlueprint.designActive();
        return player instanceof ServerPlayer sp && state(sp).active();
    }

    public static Blueprint blueprint(ServerPlayer sp) {
        return BlueprintStore.get(sp.serverLevel()).of(sp.getUUID());
    }

    public static void toggle(ServerPlayer sp) {
        long now = sp.serverLevel().getGameTime();
        Long last = LAST_TOGGLE.get(sp.getUUID());
        if (last != null && now - last < TOGGLE_INTERVAL && now >= last) return;
        LAST_TOGGLE.put(sp.getUUID(), now);
        if (state(sp).active()) {
            exit(sp, true);
            return;
        }
        if (!(sp.getMainHandItem().getItem() instanceof GlyphToolItem)) return;
        String why = whyNot(sp);
        if (why != null) {
            sp.displayClientMessage(Component.translatable(why).withStyle(ChatFormatting.RED), true);
            sp.playNotifySound(SoundEvents.NOTE_BLOCK_BASS.value(), SoundSource.PLAYERS, 0.5f, 0.6f);
            return;
        }
        enter(sp);
    }

    /**
     * Design mode protects you from harm, so it can't be a panic button: only start it standing on
     * solid ground, out of danger and out of a fight. Creative players skip the checks.
     * @return a translation key saying why not, or null if it's fine
     */
    private static @Nullable String whyNot(ServerPlayer sp) {
        if (sp.isSpectator() || sp.isPassenger() || sp.isSleeping() || !sp.isAlive()) return "message.glyphwright.design_blocked";
        if (sp.containerMenu != sp.inventoryMenu) return "message.glyphwright.design_blocked";
        if (sp.isCreative()) return null;
        if (!sp.onGround() || sp.isFallFlying() || sp.isInWater() || sp.isInLava() || sp.isOnFire() || sp.isFullyFrozen()) {
            return "message.glyphwright.design_not_safe";
        }
        boolean recentlyHurt = sp.hurtTime > 0
                || (sp.getLastHurtByMob() != null && sp.tickCount - sp.getLastHurtByMobTimestamp() < 200);
        if (recentlyHurt) return "message.glyphwright.design_in_combat";
        return null;
    }

    private static void enter(ServerPlayer sp) {
        sp.setData(ModAttachments.DESIGN.get(), new DesignState(true, sp.position(), sp.getYRot(), sp.getXRot(),
                sp.level().dimension(), sp.getAbilities().mayfly, sp.getAbilities().flying));
        LAST_INSIDE.put(sp.getUUID(), sp.position());
        sp.stopUsingItem();
        sp.getAbilities().mayfly = true;
        sp.getAbilities().flying = true;
        sp.onUpdateAbilities();
        sp.getMainHandItem().remove(ModDataComponents.ANCHOR.get());
        sendStatus(sp);
        sp.playNotifySound(SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 0.5f, 1.6f);
        sparkle(sp, sp.position().add(0, 1, 0), 30, 0.6);
        sp.displayClientMessage(Component.translatable("message.glyphwright.design_on").withStyle(ChatFormatting.AQUA), true);
    }

    /** Leave Design mode. {@code returnHome}: put the player back where they entered (not in creative). */
    public static void exit(ServerPlayer sp, boolean returnHome) {
        DesignState was = state(sp);
        sp.removeData(ModAttachments.DESIGN.get());
        LAST_INSIDE.remove(sp.getUUID());
        GameType mode = sp.gameMode.getGameModeForPlayer();
        mode.updatePlayerAbilities(sp.getAbilities());
        // Hand back flight another mod gave before Design mode (it may also re-grant it itself next tick).
        if (was.hadFlight()) {
            sp.getAbilities().mayfly = true;
            sp.getAbilities().flying = was.wasFlying();
        }
        sp.onUpdateAbilities();
        ItemStack held = sp.getMainHandItem();
        if (held.getItem() instanceof GlyphToolItem) held.remove(ModDataComponents.ANCHOR.get());
        if (returnHome && was.active() && mode != GameType.CREATIVE && mode != GameType.SPECTATOR) {
            ServerLevel home = sp.server.getLevel(was.dimension());
            if (home != null) {
                Vec3 at = was.entry();
                sp.teleportTo(home, at.x, at.y, at.z, was.yRot(), was.xRot());
                sp.resetFallDistance();
            }
        }
        sendStatus(sp);
        if (sp.isAlive()) {
            sp.playNotifySound(SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 0.5f, 1.6f);
            sp.displayClientMessage(Component.translatable("message.glyphwright.design_off"), true);
        }
    }

    private static void tick(ServerPlayer sp) {
        DesignState s = state(sp);
        if (!s.active()) return;
        if (sp.isSpectator() || sp.level().dimension() != s.dimension()) {
            exit(sp, false);
            return;
        }
        // Other mods (or a game mode refresh) may take flight away; Design mode always flies.
        if (!sp.getAbilities().mayfly) {
            sp.getAbilities().mayfly = true;
            sp.getAbilities().flying = true;
            sp.onUpdateAbilities();
        }
        // Stay on the leash: past the edge, go back to the last spot you were at inside it.
        double max = GlyphwrightConfig.DESIGN_MAX_DISTANCE.get();
        if (sp.position().distanceToSqr(s.entry()) > max * max) {
            Vec3 back = LAST_INSIDE.getOrDefault(sp.getUUID(), s.entry());
            sp.connection.teleport(back.x, back.y, back.z, sp.getYRot(), sp.getXRot());
            sp.setDeltaMovement(Vec3.ZERO);
            sp.displayClientMessage(Component.translatable("message.glyphwright.design_edge").withStyle(ChatFormatting.GOLD), true);
        } else {
            LAST_INSIDE.put(sp.getUUID(), sp.position());
        }
    }

    private static void sendStatus(ServerPlayer sp) {
        DesignState s = state(sp);
        PacketDistributor.sendToPlayer(sp, new DesignStatusPayload(s.active(), s.entry().x, s.entry().y, s.entry().z,
                GlyphwrightConfig.DESIGN_MAX_DISTANCE.get()));
    }

    /** Send the whole blueprint for the player's current dimension, plus their Design status. */
    public static void sync(ServerPlayer sp) {
        Blueprint bp = blueprint(sp);
        List<Long> positions = new ArrayList<>();
        List<Integer> states = new ArrayList<>();
        boolean first = true;
        for (Map.Entry<BlockPos, BlockState> e : bp.ghosts().entrySet()) {
            positions.add(e.getKey().asLong());
            states.add(Block.getId(e.getValue()));
            if (positions.size() == SYNC_CHUNK) {
                PacketDistributor.sendToPlayer(sp, new BlueprintSyncPayload(first, List.copyOf(positions), List.copyOf(states)));
                positions.clear();
                states.clear();
                first = false;
            }
        }
        if (first || !positions.isEmpty()) PacketDistributor.sendToPlayer(sp, new BlueprintSyncPayload(first, positions, states));
        sendStatus(sp);
    }

    // ---------------------------------------------------------------- editing

    /** Whether a block can be a ghost: same rule as copying, so everything designed can be built. */
    public static boolean designable(Block block) {
        return Clipboard.sanitize(block.defaultBlockState()) != null;
    }

    /** A spot a ghost may go: loaded, in build height, empty in the world, no ghost yet. */
    public static boolean free(Level level, Blueprint bp, BlockPos pos) {
        return level.isLoaded(pos) && !level.isOutsideBuildHeight(pos) && level.getBlockState(pos).canBeReplaced()
                && bp.get(pos) == null;
    }

    /** Change ghosts, remember the change for undo, save, and tell the owner's client. */
    public static int edit(ServerPlayer sp, Map<BlockPos, BlockState> changes, boolean undoable) {
        if (changes.isEmpty()) return 0;
        Blueprint bp = blueprint(sp);
        List<Change> undo = new ArrayList<>(changes.size());
        List<Long> positions = new ArrayList<>(changes.size());
        List<Integer> states = new ArrayList<>(changes.size());
        for (Map.Entry<BlockPos, BlockState> e : changes.entrySet()) {
            BlockState before = bp.set(e.getKey(), e.getValue());
            undo.add(new Change(e.getKey().immutable(), before));
            positions.add(e.getKey().asLong());
            states.add(e.getValue() == null ? 0 : Block.getId(e.getValue()));
        }
        BlueprintStore.get(sp.serverLevel()).setDirty();
        for (int from = 0; from < positions.size(); from += SYNC_CHUNK) {
            int to = Math.min(positions.size(), from + SYNC_CHUNK);
            PacketDistributor.sendToPlayer(sp, new BlueprintSyncPayload(false,
                    List.copyOf(positions.subList(from, to)), List.copyOf(states.subList(from, to))));
        }
        if (undoable) {
            Deque<UndoStep> steps = UNDO.computeIfAbsent(sp.getUUID(), id -> new ArrayDeque<>());
            steps.push(new UndoStep(sp.level().dimension(), undo));
            while (steps.size() > UNDO_STEPS) steps.removeLast();
        }
        return changes.size();
    }

    public static void pick(ServerPlayer sp, Block block) {
        ItemStack tool = sp.getMainHandItem();
        if (!(tool.getItem() instanceof GlyphToolItem)) return;
        if (!designable(block)) {
            sp.displayClientMessage(Component.translatable("message.glyphwright.not_designable", block.getName())
                    .withStyle(ChatFormatting.RED), true);
            return;
        }
        if (!carries(sp, tool, block)) {
            sp.displayClientMessage(Component.translatable("message.glyphwright.design_not_carried", block.getName())
                    .withStyle(ChatFormatting.RED), true);
            return;
        }
        tool.set(ModDataComponents.DESIGN_BLOCK.get(), block);
        sp.displayClientMessage(Component.translatable("message.glyphwright.design_block", block.getName()), true);
    }

    /**
     * Ghosts may only be blocks you carry (Calvin's rule), so designs stay buildable from what you own.
     * Creative players and the Ascended Glyph may use any block.
     */
    public static boolean carries(Player player, ItemStack tool, Block block) {
        if (player.getAbilities().instabuild) return true;
        if (tool.getItem() instanceof GlyphToolItem glyph && glyph.tier() == io.github.dvrkstvr.glyphwright.tool.ToolTier.ASCENDED) return true;
        return io.github.dvrkstvr.glyphwright.engine.source.PlayerInventorySource.countUsable(player, block.asItem()) > 0;
    }

    public static void handleAction(ServerPlayer sp, DesignActionPayload action) {
        if (!state(sp).active()) return;
        ItemStack tool = sp.getMainHandItem();
        if (!(tool.getItem() instanceof GlyphToolItem item)) return;
        long now = sp.serverLevel().getGameTime();
        Long last = LAST_ACTION.get(sp.getUUID());
        int interval = action.action() == DesignActionPayload.USE ? USE_INTERVAL : 1;
        if (last != null && now >= last && now - last < interval) return;
        LAST_ACTION.put(sp.getUUID(), now);
        if (action.action() == DesignActionPayload.UNDO) {
            undo(sp);
            return;
        }
        ServerLevel level = sp.serverLevel();
        BlockPos pos = action.pos();
        double reach = REACH + 2;
        if (!level.isLoaded(pos) || sp.getEyePosition().distanceToSqr(Vec3.atCenterOf(pos)) > reach * reach) return;
        Blueprint bp = blueprint(sp);
        BlockState ghost = bp.get(pos);
        switch (action.action()) {
            case DesignActionPayload.REMOVE -> {
                if (ghost == null) return;
                Map<BlockPos, BlockState> change = new HashMap<>();
                change.put(pos, null);
                edit(sp, change, true);
                sp.playNotifySound(SoundEvents.AMETHYST_BLOCK_HIT, SoundSource.PLAYERS, 0.6f, 0.8f);
            }
            case DesignActionPayload.PICK -> pick(sp, (ghost != null ? ghost : level.getBlockState(pos)).getBlock());
            case DesignActionPayload.USE -> use(sp, item, tool, bp, pos, ghost != null, action.face(), action.location());
            default -> { }
        }
    }

    private static void use(ServerPlayer sp, GlyphToolItem item, ItemStack tool, Blueprint bp, BlockPos pos,
                            boolean onGhost, Direction face, Vec3 location) {
        Level level = sp.level();
        ShapeMode mode = GlyphToolItem.shape(tool);
        // Same rule as real building: replaceable spots (grass) are built into, solid ones (and ghosts) beside.
        BlockPos target = !onGhost && level.getBlockState(pos).canBeReplaced() ? pos : pos.relative(face);
        int room = GlyphwrightConfig.BLUEPRINT_MAX_GHOSTS.get() - bp.size();
        int max = Math.min(GlyphwrightConfig.DESIGN_MAX_PER_ACTION.get(), Math.max(room, 0));
        Predicate<BlockPos> free = p -> free(level, bp, p);

        if (mode.isTerrain()) {
            sp.displayClientMessage(Component.translatable("message.glyphwright.design_no_terrain").withStyle(ChatFormatting.RED), true);
            return;
        }
        if (mode == ShapeMode.COPY) {
            copy(sp, tool, bp, pos);
            return;
        }
        if (mode == ShapeMode.MOVE) {
            pickUp(sp, tool, bp, pos, onGhost);
            return;
        }
        if (mode == ShapeMode.PASTE || mode == ShapeMode.ARRAY) {
            Clipboard.PastePlan plan = GlyphToolItem.pastePlan(tool, target, sp.getDirection(), max, free);
            if (plan == null) {
                sp.displayClientMessage(Component.translatable("message.glyphwright.clipboard_empty"), true);
                return;
            }
            if (refuse(sp, plan.problem(), room)) return;
            Map<BlockPos, BlockState> changes = new LinkedHashMap<>();
            Block missing = null;
            for (Placement p : plan.placements()) {
                // Same rule as picking: only blocks you carry become ghosts.
                if (carries(sp, tool, p.state().getBlock())) changes.put(p.pos(), p.state());
                else if (missing == null) missing = p.state().getBlock();
            }
            placed(sp, changes);
            if (missing != null) {
                sp.displayClientMessage(Component.translatable("message.glyphwright.design_skipped", missing.getName())
                        .withStyle(ChatFormatting.GOLD), true);
            }
            return;
        }

        Block block = tool.get(ModDataComponents.DESIGN_BLOCK.get());
        if (block == null || !designable(block)) {
            sp.displayClientMessage(Component.translatable("message.glyphwright.design_no_block").withStyle(ChatFormatting.RED), true);
            return;
        }
        if (!carries(sp, tool, block)) {
            sp.displayClientMessage(Component.translatable("message.glyphwright.design_not_carried", block.getName())
                    .withStyle(ChatFormatting.RED), true);
            return;
        }
        if (mode.usesAnchor()) {
            BlockPos anchor = tool.get(ModDataComponents.ANCHOR.get());
            if (anchor == null) {
                tool.set(ModDataComponents.ANCHOR.get(), target);
                sp.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.5f, 1.4f);
                sp.displayClientMessage(Component.translatable("message.glyphwright.anchor_set"), true);
                return;
            }
            BlockPos[] box = Shapes.bounds(mode, anchor, target);
            if (!level.hasChunksAt(box[0], box[1])) {
                refuse(sp, Shapes.Problem.NOT_LOADED, room);
                return;
            }
            Shapes.Plan plan = Shapes.plan(mode, anchor, target, max, free);
            if (refuse(sp, plan.problem(), room)) return;
            tool.remove(ModDataComponents.ANCHOR.get());
            placed(sp, fill(plan.positions(), placementState(sp, block, target, face, location)));
            return;
        }
        Shapes.Plan plan;
        if (mode.isBrush()) {
            int r = GlyphToolItem.radius(tool);
            BlockPos center = mode == ShapeMode.BALL ? target.relative(face, r) : target;
            BlockPos[] box = Shapes.brushBounds(mode, center, r);
            if (!level.hasChunksAt(box[0], box[1])) {
                refuse(sp, Shapes.Problem.NOT_LOADED, room);
                return;
            }
            plan = Shapes.brush(mode, center, r, max, free);
        } else {
            plan = Shapes.plan(ShapeMode.SINGLE, target, target, max, free);
        }
        if (refuse(sp, plan.problem(), room)) return;
        placed(sp, fill(plan.positions(), placementState(sp, block, target, face, location)));
    }

    private static Map<BlockPos, BlockState> fill(List<BlockPos> positions, BlockState state) {
        Map<BlockPos, BlockState> out = new LinkedHashMap<>();
        for (BlockPos p : positions) out.put(p, state);
        return out;
    }

    /** Commit new ghosts with a little feedback. */
    private static void placed(ServerPlayer sp, Map<BlockPos, BlockState> changes) {
        if (changes.isEmpty()) {
            sp.displayClientMessage(Component.translatable("message.glyphwright.design_nothing"), true);
            return;
        }
        int n = edit(sp, changes, true);
        float pitch = 1.2f + sp.getRandom().nextFloat() * 0.4f;
        sp.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.7f, pitch);
        int step = Math.max(1, changes.size() / MAX_SPARKLES);
        int i = 0;
        for (BlockPos p : changes.keySet()) {
            if (i++ % step == 0) sparkle(sp, Vec3.atCenterOf(p), 2, 0.3);
        }
        if (n > 1) sp.displayClientMessage(Component.translatable("message.glyphwright.design_placed", n), true);
    }

    /** Over a limit or not loaded: say why. @return true if refused */
    private static boolean refuse(ServerPlayer sp, Shapes.Problem problem, int room) {
        if (problem == Shapes.Problem.NONE) return false;
        Component why = switch (problem) {
            case TOO_MANY_BLOCKS -> room <= GlyphwrightConfig.DESIGN_MAX_PER_ACTION.get()
                    ? Component.translatable("message.glyphwright.blueprint_full", GlyphwrightConfig.BLUEPRINT_MAX_GHOSTS.get())
                    : Component.translatable("message.glyphwright.too_big", GlyphwrightConfig.DESIGN_MAX_PER_ACTION.get());
            case TOO_LARGE_AREA -> Component.translatable("message.glyphwright.too_far");
            default -> Component.translatable("message.glyphwright.not_loaded");
        };
        sp.displayClientMessage(why.copy().withStyle(ChatFormatting.RED), true);
        sp.playNotifySound(SoundEvents.NOTE_BLOCK_BASS.value(), SoundSource.PLAYERS, 0.5f, 0.6f);
        return true;
    }

    /**
     * Move: take the ghost structure you clicked (every ghost joined to it) off the blueprint and into
     * the clipboard, then switch to Paste so it follows your aim; turn and mirror it, click to put it down.
     */
    private static void pickUp(ServerPlayer sp, ItemStack tool, Blueprint bp, BlockPos pos, boolean onGhost) {
        if (!onGhost) {
            sp.displayClientMessage(Component.translatable("message.glyphwright.move_aim"), true);
            return;
        }
        int cap = Math.min(GlyphwrightConfig.CLIPBOARD_MAX_BLOCKS.get(), GlyphwrightConfig.DESIGN_MAX_PER_ACTION.get());
        List<BlockPos> group = structure(bp::get, pos, cap + 1);
        if (group.size() > cap) {
            sp.displayClientMessage(Component.translatable("message.glyphwright.copy_too_big", cap).withStyle(ChatFormatting.RED), true);
            return;
        }
        Map<BlockPos, BlockState> blocks = new LinkedHashMap<>();
        Map<BlockPos, BlockState> removal = new LinkedHashMap<>();
        for (BlockPos p : group) {
            // Only take what the clipboard can hold; anything else stays where it is.
            if (Clipboard.sanitize(bp.get(p)) == null) continue;
            blocks.put(p, bp.get(p));
            removal.put(p, null);
        }
        if (blocks.isEmpty()) return;
        Clipboard moved = Clipboard.of(blocks, pos);
        tool.set(ModDataComponents.CLIPBOARD.get(), moved);
        PasteSettings settings = GlyphToolItem.pasteSettings(tool);
        tool.set(ModDataComponents.PASTE.get(), new PasteSettings(0, false, settings.count()));
        tool.set(ModDataComponents.SHAPE.get(), ShapeMode.PASTE);
        edit(sp, removal, true);
        sp.playNotifySound(SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 0.7f, 0.9f);
        sp.displayClientMessage(Component.translatable("message.glyphwright.move_picked", moved.size()), true);
    }

    /** Ghosts joined to {@code start} by a face, edge or corner (built or not), at most {@code max}. */
    public static List<BlockPos> structure(java.util.function.Function<BlockPos, BlockState> ghosts, BlockPos start, int max) {
        List<BlockPos> out = new ArrayList<>();
        if (ghosts.apply(start) == null) return out;
        java.util.Set<BlockPos> seen = new java.util.HashSet<>();
        Deque<BlockPos> queue = new ArrayDeque<>();
        queue.add(start);
        seen.add(start);
        while (!queue.isEmpty() && out.size() < max) {
            BlockPos p = queue.poll();
            out.add(p);
            for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
                BlockPos n = p.offset(dx, dy, dz);
                if (seen.contains(n) || ghosts.apply(n) == null) continue;
                seen.add(n);
                queue.add(n);
            }
        }
        return out;
    }

    /** Copy in Design mode reads ghosts too, so designs can be copied and arranged. */
    private static void copy(ServerPlayer sp, ItemStack tool, Blueprint bp, BlockPos corner) {
        BlockPos anchor = tool.get(ModDataComponents.ANCHOR.get());
        if (anchor == null) {
            tool.set(ModDataComponents.ANCHOR.get(), corner);
            sp.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.5f, 1.4f);
            sp.displayClientMessage(Component.translatable("message.glyphwright.anchor_set"), true);
            return;
        }
        tool.remove(ModDataComponents.ANCHOR.get());
        Level level = sp.level();
        int cap = GlyphwrightConfig.CLIPBOARD_MAX_BLOCKS.get();
        long volume = (long) (Math.abs(anchor.getX() - corner.getX()) + 1) * (Math.abs(anchor.getY() - corner.getY()) + 1)
                * (Math.abs(anchor.getZ() - corner.getZ()) + 1);
        if (volume > Math.min(Shapes.MAX_SCAN_VOLUME, cap * 16L)) {
            refuse(sp, Shapes.Problem.TOO_LARGE_AREA, Integer.MAX_VALUE);
            return;
        }
        if (!level.hasChunksAt(anchor, corner)) {
            refuse(sp, Shapes.Problem.NOT_LOADED, Integer.MAX_VALUE);
            return;
        }
        Clipboard clip = Clipboard.capture(withGhosts(level, bp), anchor, corner, cap);
        if (clip == null) {
            sp.displayClientMessage(Component.translatable("message.glyphwright.copy_too_big", cap).withStyle(ChatFormatting.RED), true);
            return;
        }
        tool.set(ModDataComponents.CLIPBOARD.get(), clip);
        sp.playNotifySound(SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 0.7f, 1.2f);
        sp.displayClientMessage(Component.translatable("message.glyphwright.copied", clip.size()), true);
    }

    /** The world as Design mode sees it: ghosts where there are ghosts, real blocks elsewhere. */
    private static BlockGetter withGhosts(Level level, Blueprint bp) {
        return new BlockGetter() {
            @Override
            public @Nullable BlockEntity getBlockEntity(BlockPos pos) {
                return null;
            }

            @Override
            public BlockState getBlockState(BlockPos pos) {
                BlockState ghost = bp.get(pos);
                return ghost != null ? ghost : level.getBlockState(pos);
            }

            @Override
            public FluidState getFluidState(BlockPos pos) {
                return getBlockState(pos).getFluidState();
            }

            @Override
            public int getHeight() {
                return level.getHeight();
            }

            @Override
            public int getMinBuildHeight() {
                return level.getMinBuildHeight();
            }
        };
    }

    /**
     * The state the block would get if you placed it here by hand (stairs face you, logs follow the face).
     * The client runs the same code for the preview.
     */
    public static BlockState placementState(Player sp, Block block, BlockPos target, Direction face, Vec3 location) {
        BlockState state = null;
        try {
            BlockHitResult hit = new BlockHitResult(location, face, target, false);
            state = block.getStateForPlacement(new BlockPlaceContext(sp.level(), sp, InteractionHand.MAIN_HAND,
                    new ItemStack(block.asItem()), hit));
        } catch (RuntimeException e) {
            // Some modded blocks expect a real placement; fall back to the default state.
        }
        BlockState clean = state == null ? null : Clipboard.sanitize(state);
        if (clean == null || clean.getBlock() != block) clean = Clipboard.sanitize(block.defaultBlockState());
        return clean != null ? clean : block.defaultBlockState();
    }

    private static void undo(ServerPlayer sp) {
        Deque<UndoStep> steps = UNDO.get(sp.getUUID());
        // Only undo changes made in this dimension; others wait until you're back there.
        UndoStep step = null;
        if (steps != null) {
            for (UndoStep candidate : steps) {
                if (candidate.dimension() == sp.level().dimension()) {
                    step = candidate;
                    break;
                }
            }
        }
        if (step == null) {
            sp.displayClientMessage(Component.translatable("message.glyphwright.nothing_to_undo"), true);
            return;
        }
        steps.remove(step);
        Map<BlockPos, BlockState> back = new LinkedHashMap<>();
        for (int i = step.changes().size() - 1; i >= 0; i--) {
            Change c = step.changes().get(i);
            back.put(c.pos(), c.before());
        }
        edit(sp, back, false);
        sp.playNotifySound(SoundEvents.AMETHYST_BLOCK_BREAK, SoundSource.PLAYERS, 0.6f, 1.0f);
        sp.displayClientMessage(Component.translatable("message.glyphwright.design_undo", back.size()), true);
    }

    private static void sparkle(ServerPlayer sp, Vec3 at, int count, double spread) {
        sp.serverLevel().sendParticles(sp, ParticleTypes.END_ROD, false, at.x, at.y, at.z, count,
                spread, spread, spread, 0.01);
    }

    // ---------------------------------------------------------------- commands

    private static void registerCommands(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("glyphwright")
                .then(Commands.literal("blueprint")
                        .then(Commands.literal("clear").executes(DesignMode::clearCommand))
                        .then(Commands.literal("info").executes(DesignMode::infoCommand))));
    }

    private static int clearCommand(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer sp = ctx.getSource().getPlayerOrException();
        Blueprint bp = blueprint(sp);
        Map<BlockPos, BlockState> changes = new LinkedHashMap<>();
        for (BlockPos p : bp.ghosts().keySet()) changes.put(p, null);
        int n = edit(sp, changes, true);
        ctx.getSource().sendSuccess(() -> Component.translatable("message.glyphwright.blueprint_cleared", n), false);
        return n;
    }

    private static int infoCommand(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer sp = ctx.getSource().getPlayerOrException();
        Blueprint bp = blueprint(sp);
        ctx.getSource().sendSuccess(() -> Component.translatable("message.glyphwright.blueprint_info", bp.size(),
                GlyphwrightConfig.BLUEPRINT_MAX_GHOSTS.get()), false);
        // Only what still has to be built (loaded ghosts not yet matched in the world).
        Map<net.minecraft.world.item.Item, Integer> needed = new HashMap<>();
        for (Map.Entry<BlockPos, BlockState> e : bp.ghosts().entrySet()) {
            if (!BlueprintBuilder.unbuilt(sp.level(), e.getKey(), e.getValue())) continue;
            net.minecraft.world.item.Item item = Clipboard.itemFor(e.getValue());
            if (item != null) needed.merge(item, 1, Integer::sum);
        }
        needed.entrySet().stream()
                .sorted((a, b) -> Integer.compare(b.getValue(), a.getValue()))
                .limit(12)
                .forEach(e -> ctx.getSource().sendSuccess(() -> Component.literal("  " + e.getValue() + " × ")
                        .append(e.getKey().getDescription()), false));
        return bp.size();
    }
}
