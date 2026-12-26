package com.createmoremusic.registry;

import com.createmoremusic.CreateMoreMusic;
import com.createmoremusic.component.TrackInfo;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModDataComponents {

    public static final DeferredRegister.DataComponents DATA_COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, CreateMoreMusic.MOD_ID);

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<TrackInfo>> TRACK_INFO =
            DATA_COMPONENTS.registerComponentType("track_info", builder -> builder
                    .persistent(TrackInfo.CODEC)
                    .networkSynchronized(TrackInfo.STREAM_CODEC)
                    .cacheEncoding());

    private ModDataComponents() {
    }
}
