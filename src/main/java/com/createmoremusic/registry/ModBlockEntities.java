package com.createmoremusic.registry;

import com.createmoremusic.CreateMoreMusic;
import com.createmoremusic.block.LinkedJukeboxBlockEntity;
import com.createmoremusic.block.LinkedSpeakerBlockEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModBlockEntities {

    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, CreateMoreMusic.MOD_ID);

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<LinkedSpeakerBlockEntity>> LINKED_SPEAKER =
            BLOCK_ENTITIES.register("linked_speaker",
                    () -> BlockEntityType.Builder.of(
                            (pos, state) -> new LinkedSpeakerBlockEntity(ModBlockEntities.LINKED_SPEAKER.get(), pos, state),
                            ModBlocks.LINKED_SPEAKER.get()
                    ).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<LinkedJukeboxBlockEntity>> LINKED_JUKEBOX =
            BLOCK_ENTITIES.register("linked_jukebox",
                    () -> BlockEntityType.Builder.of(
                            (pos, state) -> new LinkedJukeboxBlockEntity(ModBlockEntities.LINKED_JUKEBOX.get(), pos, state),
                            ModBlocks.LINKED_JUKEBOX.get()
                    ).build(null));

    private ModBlockEntities() {
    }
}
