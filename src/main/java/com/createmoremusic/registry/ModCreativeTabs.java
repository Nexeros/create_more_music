package com.createmoremusic.registry;

import com.createmoremusic.CreateMoreMusic;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModCreativeTabs {

    public static final DeferredRegister<CreativeModeTab> CREATIVE_MODE_TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, CreateMoreMusic.MOD_ID);

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> MAIN_TAB = CREATIVE_MODE_TABS.register("main",
            () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.create_more_music"))
                    .icon(() -> new ItemStack(ModBlocks.LINKED_JUKEBOX.get()))
                    .displayItems((params, output) -> {
                        output.accept(ModBlocks.LINKED_JUKEBOX.get());
                        output.accept(ModBlocks.LINKED_SPEAKER.get());
                        output.accept(ModItems.EMPTY_DISK.get());
                        output.accept(ModItems.UNPRESSED_DISK.get());
                        output.accept(ModItems.PRESSED_DISK.get());
                    })
                    .build());

    private ModCreativeTabs() {
    }
}
