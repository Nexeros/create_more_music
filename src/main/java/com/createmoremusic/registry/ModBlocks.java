package com.createmoremusic.registry;

import com.createmoremusic.CreateMoreMusic;
import com.createmoremusic.block.LinkedJukeboxBlock;
import com.createmoremusic.block.LinkedSpeakerBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModBlocks {

    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(CreateMoreMusic.MOD_ID);

    public static final DeferredBlock<LinkedSpeakerBlock> LINKED_SPEAKER = BLOCKS.register("linked_speaker",
            () -> new LinkedSpeakerBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_BROWN)
                    .strength(2.5f, 4.0f)
                    .sound(SoundType.WOOD)
                    .noOcclusion()));

    public static final DeferredBlock<LinkedJukeboxBlock> LINKED_JUKEBOX = BLOCKS.register("linked_jukebox",
            () -> new LinkedJukeboxBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.TERRACOTTA_BROWN)
                    .strength(3.0f, 6.0f)
                    .sound(SoundType.WOOD)
                    .noOcclusion()));

    private ModBlocks() {
    }
}
