// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.registry;

import com.mojang.serialization.Codec;
import io.github.dvrkstvr.glyphwright.Glyphwright;
import io.github.dvrkstvr.glyphwright.engine.Clipboard;
import io.github.dvrkstvr.glyphwright.engine.PasteSettings;
import io.github.dvrkstvr.glyphwright.engine.ShapeMode;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.Block;
import net.minecraft.network.codec.ByteBufCodecs;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Tool state lives in data components on the item stack, never in raw NBT. */
public final class ModDataComponents {
    public static final DeferredRegister<DataComponentType<?>> REGISTER =
            DeferredRegister.create(Registries.DATA_COMPONENT_TYPE, Glyphwright.MOD_ID);

    /** First corner of the shape the player is drawing (set by the first click). */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<BlockPos>> ANCHOR =
            REGISTER.register("anchor", () -> DataComponentType.<BlockPos>builder()
                    .persistent(BlockPos.CODEC)
                    .networkSynchronized(BlockPos.STREAM_CODEC)
                    .build());

    /** Which shape the tool draws (line, wall, floor, box, fill). Absent means line. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<ShapeMode>> SHAPE =
            REGISTER.register("shape", () -> DataComponentType.<ShapeMode>builder()
                    .persistent(ShapeMode.CODEC)
                    .networkSynchronized(ShapeMode.STREAM_CODEC)
                    .build());

    /** Brush radius in blocks. Absent means {@link #DEFAULT_RADIUS}. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> BRUSH_RADIUS =
            REGISTER.register("brush_radius", () -> DataComponentType.<Integer>builder()
                    .persistent(Codec.INT)
                    .networkSynchronized(ByteBufCodecs.VAR_INT)
                    .build());
    public static final int DEFAULT_RADIUS = 1;

    /** Blocks copied with the Copy mode. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Clipboard>> CLIPBOARD =
            REGISTER.register("clipboard", () -> DataComponentType.<Clipboard>builder()
                    .persistent(Clipboard.CODEC)
                    .networkSynchronized(Clipboard.STREAM_CODEC)
                    .build());

    /** Turn, mirror and array count for pasting. Absent means {@link PasteSettings#DEFAULT}. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<PasteSettings>> PASTE =
            REGISTER.register("paste", () -> DataComponentType.<PasteSettings>builder()
                    .persistent(PasteSettings.CODEC)
                    .networkSynchronized(PasteSettings.STREAM_CODEC)
                    .build());

    /** The block Design mode places as ghosts (middle-click a block or use the block picker). */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Block>> DESIGN_BLOCK =
            REGISTER.register("design_block", () -> DataComponentType.<Block>builder()
                    .persistent(BuiltInRegistries.BLOCK.byNameCodec())
                    .networkSynchronized(ByteBufCodecs.registry(Registries.BLOCK))
                    .build());

    /** Stored Forge Energy for powered tiers. */
    /** Terrain brush digs instead of raising. Absent means raise. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Boolean>> TERRAIN_LOWER =
            REGISTER.register("terrain_lower", () -> DataComponentType.<Boolean>builder()
                    .persistent(com.mojang.serialization.Codec.BOOL)
                    .networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.BOOL)
                    .build());

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> ENERGY =
            REGISTER.register("energy", () -> DataComponentType.<Integer>builder()
                    .persistent(Codec.INT)
                    .networkSynchronized(ByteBufCodecs.VAR_INT)
                    .build());

    private ModDataComponents() {}
}
