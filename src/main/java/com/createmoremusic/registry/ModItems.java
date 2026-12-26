package com.createmoremusic.registry;

import com.createmoremusic.CreateMoreMusic;
import com.createmoremusic.item.EmptyDiskItem;
import com.createmoremusic.item.PressedDiskItem;
import com.createmoremusic.item.UnpressedDiskItem;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModItems {

    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(CreateMoreMusic.MOD_ID);

    public static final DeferredItem<Item> EMPTY_DISK = ITEMS.register("empty_disk",
            () -> new EmptyDiskItem(new Item.Properties().stacksTo(16)));

    public static final DeferredItem<Item> UNPRESSED_DISK = ITEMS.register("unpressed_disk",
            () -> new UnpressedDiskItem(new Item.Properties().stacksTo(1)));

    public static final DeferredItem<Item> PRESSED_DISK = ITEMS.register("pressed_disk",
            () -> new PressedDiskItem(new Item.Properties().stacksTo(1)));

    public static final DeferredItem<BlockItem> LINKED_SPEAKER = ITEMS.registerSimpleBlockItem(ModBlocks.LINKED_SPEAKER);
    public static final DeferredItem<BlockItem> LINKED_JUKEBOX = ITEMS.registerSimpleBlockItem(ModBlocks.LINKED_JUKEBOX);

    private ModItems() {
    }
}
