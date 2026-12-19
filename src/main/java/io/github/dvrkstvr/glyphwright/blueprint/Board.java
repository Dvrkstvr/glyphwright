// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.blueprint;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.github.dvrkstvr.glyphwright.GlyphwrightConfig;
import io.github.dvrkstvr.glyphwright.engine.Clipboard;
import io.github.dvrkstvr.glyphwright.engine.PasteSettings;
import io.github.dvrkstvr.glyphwright.engine.ShapeMode;
import io.github.dvrkstvr.glyphwright.network.TemplateActionPayload;
import io.github.dvrkstvr.glyphwright.network.TemplateListPayload;
import io.github.dvrkstvr.glyphwright.registry.ModDataComponents;
import io.github.dvrkstvr.glyphwright.tool.GlyphToolItem;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

/**
 * The blueprint board: a library of named templates per player. Save your clipboard, load a template
 * back onto the glyph (in Paste mode, so in Design mode it goes down as ghosts), delete, or import a
 * structure file (structure-block saves, datapack or vanilla structures).
 */
public final class Board {
    private static final int ACTION_INTERVAL = 4;
    private static final Map<UUID, Long> LAST_ACTION = new HashMap<>();

    private Board() {}

    public static void registerEvents(IEventBus bus) {
        bus.addListener(RegisterCommandsEvent.class, e -> e.getDispatcher().register(Commands.literal("glyphwright")
                .then(Commands.literal("template")
                        .then(Commands.literal("import")
                                .then(Commands.argument("structure", ResourceLocationArgument.id())
                                        .suggests((ctx, builder) -> SharedSuggestionProvider.suggestResource(
                                                ctx.getSource().getLevel().getStructureManager().listTemplates(), builder))
                                        .executes(Board::importCommand)))
                        .then(Commands.literal("save")
                                .then(Commands.argument("name", StringArgumentType.greedyString())
                                        .executes(ctx -> {
                                            ServerPlayer sp = ctx.getSource().getPlayerOrException();
                                            handle(sp, new TemplateActionPayload(TemplateActionPayload.SAVE, 0,
                                                    StringArgumentType.getString(ctx, "name")));
                                            return 1;
                                        }))))));
        bus.addListener(PlayerEvent.PlayerLoggedOutEvent.class, e -> LAST_ACTION.remove(e.getEntity().getUUID()));
    }

    private static int importCommand(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer sp = ctx.getSource().getPlayerOrException();
        ResourceLocation id = ResourceLocationArgument.getId(ctx, "structure");
        handle(sp, new TemplateActionPayload(TemplateActionPayload.IMPORT, 0, id.toString()));
        return 1;
    }

    public static void handle(ServerPlayer sp, TemplateActionPayload action) {
        ItemStack tool = sp.getMainHandItem();
        if (!(tool.getItem() instanceof GlyphToolItem)) {
            sp.displayClientMessage(Component.translatable("message.glyphwright.board_need_tool"), true);
            return;
        }
        if (action.action() != TemplateActionPayload.LIST) {
            long now = sp.serverLevel().getGameTime();
            Long last = LAST_ACTION.get(sp.getUUID());
            if (last != null && now >= last && now - last < ACTION_INTERVAL) return;
            LAST_ACTION.put(sp.getUUID(), now);
        }
        TemplateStore store = TemplateStore.get(sp.server);
        List<TemplateStore.Template> list = store.of(sp.getUUID());
        int index = action.index();
        switch (action.action()) {
            case TemplateActionPayload.SAVE -> {
                Clipboard clip = tool.get(ModDataComponents.CLIPBOARD.get());
                if (clip == null || clip.size() == 0) {
                    say(sp, Component.translatable("message.glyphwright.clipboard_empty"), false);
                    return;
                }
                if (save(sp, store, list, TemplateStore.clampName(action.name()), clip)) {
                    say(sp, Component.translatable("message.glyphwright.template_saved", TemplateStore.clampName(action.name())), true);
                }
            }
            case TemplateActionPayload.LOAD -> {
                if (index < 0 || index >= list.size()) return;
                load(tool, list.get(index).clipboard());
                say(sp, Component.translatable("message.glyphwright.template_loaded", list.get(index).name()), true);
            }
            case TemplateActionPayload.DELETE -> {
                if (index < 0 || index >= list.size()) return;
                TemplateStore.Template gone = list.remove(index);
                store.setDirty();
                say(sp, Component.translatable("message.glyphwright.template_deleted", gone.name()), true);
            }
            case TemplateActionPayload.IMPORT -> importStructure(sp, store, list, tool, action.name());
            default -> { }
        }
        sendList(sp, list);
    }

    private static boolean save(ServerPlayer sp, TemplateStore store, List<TemplateStore.Template> list, String name, Clipboard clip) {
        // Same name: replace it (that's how you update a template).
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).name().equals(name)) {
                list.set(i, new TemplateStore.Template(name, clip));
                store.setDirty();
                return true;
            }
        }
        if (list.size() >= TemplateStore.MAX_TEMPLATES) {
            say(sp, Component.translatable("message.glyphwright.board_full", TemplateStore.MAX_TEMPLATES), false);
            return false;
        }
        list.add(new TemplateStore.Template(name, clip));
        store.setDirty();
        return true;
    }

    /** Put a template on the glyph, straight into Paste mode and unturned. */
    private static void load(ItemStack tool, Clipboard clip) {
        tool.set(ModDataComponents.CLIPBOARD.get(), clip);
        PasteSettings settings = GlyphToolItem.pasteSettings(tool);
        tool.set(ModDataComponents.PASTE.get(), new PasteSettings(0, false, settings.count()));
        if (!GlyphToolItem.shape(tool).isClipboard() || GlyphToolItem.shape(tool) == ShapeMode.COPY) {
            tool.set(ModDataComponents.SHAPE.get(), ShapeMode.PASTE);
        }
        tool.remove(ModDataComponents.ANCHOR.get());
    }

    private static void importStructure(ServerPlayer sp, TemplateStore store, List<TemplateStore.Template> list,
                                        ItemStack tool, String raw) {
        ResourceLocation id = ResourceLocation.tryParse(raw.strip());
        Optional<StructureTemplate> template = id == null ? Optional.empty() : sp.serverLevel().getStructureManager().get(id);
        if (template.isEmpty()) {
            say(sp, Component.translatable("message.glyphwright.import_missing", raw), false);
            return;
        }
        int cap = GlyphwrightConfig.CLIPBOARD_MAX_BLOCKS.get();
        Clipboard clip = fromStructure(template.get(), sp.level().holderLookup(Registries.BLOCK), cap);
        if (clip == null) {
            say(sp, Component.translatable("message.glyphwright.copy_too_big", cap), false);
            return;
        }
        if (clip.size() == 0) {
            say(sp, Component.translatable("message.glyphwright.import_empty", raw), false);
            return;
        }
        String name = TemplateStore.clampName(id.getPath().substring(id.getPath().lastIndexOf('/') + 1));
        if (save(sp, store, list, name, clip)) {
            load(tool, clip);
            say(sp, Component.translatable("message.glyphwright.imported", clip.size(), name), true);
        }
    }

    /**
     * Read a structure file's blocks (first palette) into a clipboard, relative to its corner.
     * Block entity contents are not carried over. Null if it holds more than {@code max} blocks.
     */
    public static @Nullable Clipboard fromStructure(StructureTemplate template, HolderGetter<Block> blocks, int max) {
        CompoundTag tag = template.save(new CompoundTag());
        ListTag paletteTag = tag.contains("palettes", Tag.TAG_LIST)
                ? tag.getList("palettes", Tag.TAG_LIST).getList(0)
                : tag.getList("palette", Tag.TAG_COMPOUND);
        List<BlockState> palette = new ArrayList<>(paletteTag.size());
        for (int i = 0; i < paletteTag.size(); i++) palette.add(NbtUtils.readBlockState(blocks, paletteTag.getCompound(i)));
        ListTag blockList = tag.getList("blocks", Tag.TAG_COMPOUND);
        Map<BlockPos, BlockState> out = new LinkedHashMap<>();
        for (int i = 0; i < blockList.size(); i++) {
            CompoundTag b = blockList.getCompound(i);
            int stateId = b.getInt("state");
            if (stateId < 0 || stateId >= palette.size()) continue;
            BlockState state = palette.get(stateId);
            if (Clipboard.sanitize(state) == null) continue;
            ListTag pos = b.getList("pos", Tag.TAG_INT);
            if (pos.size() < 3) continue;
            out.put(new BlockPos(pos.getInt(0), pos.getInt(1), pos.getInt(2)), state);
            if (out.size() > max) return null;
        }
        return Clipboard.of(out, BlockPos.ZERO);
    }

    private static void sendList(ServerPlayer sp, List<TemplateStore.Template> list) {
        List<String> names = new ArrayList<>(list.size());
        List<Integer> sizes = new ArrayList<>(list.size());
        for (TemplateStore.Template t : list) {
            names.add(t.name());
            sizes.add(t.clipboard().size());
        }
        PacketDistributor.sendToPlayer(sp, new TemplateListPayload(names, sizes));
    }

    private static void say(ServerPlayer sp, Component message, boolean good) {
        sp.displayClientMessage(good ? message : message.copy().withStyle(ChatFormatting.RED), true);
        if (good) sp.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.6f, 1.3f);
        else sp.playNotifySound(SoundEvents.NOTE_BLOCK_BASS.value(), SoundSource.PLAYERS, 0.5f, 0.6f);
    }
}
