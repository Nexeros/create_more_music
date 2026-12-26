package com.createmoremusic;

import com.createmoremusic.contraption.LinkedJukeboxInteractionBehaviour;
import com.createmoremusic.contraption.LinkedJukeboxMovementBehaviour;
import com.createmoremusic.contraption.LinkedSpeakerMovementBehaviour;
import com.createmoremusic.network.ModNetworking;
import com.createmoremusic.registry.ModBlockEntities;
import com.createmoremusic.registry.ModBlocks;
import com.createmoremusic.registry.ModCreativeTabs;
import com.createmoremusic.registry.ModDataComponents;
import com.createmoremusic.registry.ModItems;
import com.createmoremusic.registry.ModMenus;
import com.mojang.logging.LogUtils;
import com.simibubi.create.api.behaviour.interaction.MovingInteractionBehaviour;
import com.simibubi.create.api.behaviour.movement.MovementBehaviour;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import org.slf4j.Logger;

@Mod(CreateMoreMusic.MOD_ID)
public class CreateMoreMusic {

    public static final String MOD_ID = "create_more_music";
    public static final Logger LOGGER = LogUtils.getLogger();

    public CreateMoreMusic(IEventBus modEventBus, ModContainer modContainer) {
        ModDataComponents.DATA_COMPONENTS.register(modEventBus);
        ModBlocks.BLOCKS.register(modEventBus);
        ModItems.ITEMS.register(modEventBus);
        ModBlockEntities.BLOCK_ENTITIES.register(modEventBus);
        ModMenus.MENUS.register(modEventBus);
        ModCreativeTabs.CREATIVE_MODE_TABS.register(modEventBus);

        modContainer.registerConfig(ModConfig.Type.SERVER, ModConfigs.SERVER_SPEC);
        modContainer.registerConfig(ModConfig.Type.CLIENT, ModConfigs.CLIENT_SPEC);

        modEventBus.addListener(this::commonSetup);
        modEventBus.addListener(ModNetworking::register);
        modEventBus.addListener(this::registerCapabilities);
    }

    private void commonSetup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            MovementBehaviour.REGISTRY.register(ModBlocks.LINKED_SPEAKER.get(), new LinkedSpeakerMovementBehaviour());
            MovementBehaviour.REGISTRY.register(ModBlocks.LINKED_JUKEBOX.get(), new LinkedJukeboxMovementBehaviour());
            MovingInteractionBehaviour.REGISTRY.register(ModBlocks.LINKED_JUKEBOX.get(), new LinkedJukeboxInteractionBehaviour());
            LOGGER.info("Create: More Music initialized with Create movement & interaction behaviours.");
        });
    }

    private void registerCapabilities(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(
                Capabilities.ItemHandler.BLOCK,
                ModBlockEntities.LINKED_JUKEBOX.get(),
                (be, side) -> be.getItemHandler()
        );
    }
}
