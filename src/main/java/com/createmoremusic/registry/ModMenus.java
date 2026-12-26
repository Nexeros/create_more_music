package com.createmoremusic.registry;

import com.createmoremusic.CreateMoreMusic;
import com.createmoremusic.menu.LinkedJukeboxMenu;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.inventory.MenuType;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModMenus {

    public static final DeferredRegister<MenuType<?>> MENUS =
            DeferredRegister.create(Registries.MENU, CreateMoreMusic.MOD_ID);

    public static final DeferredHolder<MenuType<?>, MenuType<LinkedJukeboxMenu>> LINKED_JUKEBOX =
            MENUS.register("linked_jukebox", () -> IMenuTypeExtension.create(LinkedJukeboxMenu::new));

    private ModMenus() {
    }
}
