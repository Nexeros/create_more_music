package com.createmoremusic.client;

import com.createmoremusic.CreateMoreMusic;
import com.createmoremusic.network.ModNetworking;
import com.createmoremusic.registry.ModBlockEntities;
import com.createmoremusic.registry.ModItems;
import com.createmoremusic.registry.ModMenus;
import com.simibubi.create.foundation.item.TooltipModifier;
import net.minecraft.world.item.Item;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;

@EventBusSubscriber(modid = CreateMoreMusic.MOD_ID, value = Dist.CLIENT)
public final class ClientSetup {

    private ClientSetup() {
    }

    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            ModNetworking.clientUploadStatusHandler = ClientAudioUploader::onServerStatus;
            ModNetworking.clientDownloadChunkHandler = ClientTrackCache::receiveChunk;
            ModNetworking.clientPlaybackStateHandler = ClientAudioEngine::onPlaybackState;
            ModNetworking.clientStopPlaybackHandler = ClientAudioEngine::onStopPlayback;

            registerTooltip(ModItems.LINKED_JUKEBOX.get());
            registerTooltip(ModItems.LINKED_SPEAKER.get());
            registerTooltip(ModItems.EMPTY_DISK.get());
            registerTooltip(ModItems.UNPRESSED_DISK.get());
            registerTooltip(ModItems.PRESSED_DISK.get());
        });
    }

    private static void registerTooltip(Item item) {
        TooltipModifier.REGISTRY.register(item, new CreateStyleTooltipModifier(item));
    }

    @SubscribeEvent
    public static void onRegisterRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(ModBlockEntities.LINKED_SPEAKER.get(), AudioLinkBlockEntityRenderer::new);
        event.registerBlockEntityRenderer(ModBlockEntities.LINKED_JUKEBOX.get(), AudioLinkBlockEntityRenderer::new);
    }

    @SubscribeEvent
    public static void onRegisterMenuScreens(RegisterMenuScreensEvent event) {
        event.register(ModMenus.LINKED_JUKEBOX.get(), LinkedJukeboxScreen::new);
    }
}
