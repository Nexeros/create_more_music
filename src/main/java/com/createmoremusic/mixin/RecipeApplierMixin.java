package com.createmoremusic.mixin;

import com.createmoremusic.component.TrackInfo;
import com.createmoremusic.registry.ModDataComponents;
import com.createmoremusic.registry.ModItems;
import com.simibubi.create.foundation.recipe.RecipeApplier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

@Mixin(value = RecipeApplier.class, remap = false)
public abstract class RecipeApplierMixin {

    @Inject(
            method = "applyRecipeOn(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/crafting/Recipe;Z)Ljava/util/List;",
            at = @At("RETURN")
    )
    private static void createMoreMusic$preserveTrackInfo(
            Level level,
            ItemStack stack,
            Recipe<?> recipe,
            boolean returnProcessingRemainder,
            CallbackInfoReturnable<List<ItemStack>> cir
    ) {
        if (!stack.is(ModItems.UNPRESSED_DISK.get())) {
            return;
        }
        TrackInfo info = stack.get(ModDataComponents.TRACK_INFO.get());
        if (info == null) {
            return;
        }
        List<ItemStack> results = cir.getReturnValue();
        if (results == null) {
            return;
        }
        for (ItemStack result : results) {
            if (result.is(ModItems.PRESSED_DISK.get())) {
                result.set(ModDataComponents.TRACK_INFO.get(), info);
            }
        }
    }
}
