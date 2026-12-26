package com.createmoremusic.item;

import com.createmoremusic.component.TrackInfo;
import com.createmoremusic.registry.ModDataComponents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

public class PressedDiskItem extends Item {

    public PressedDiskItem(Properties properties) {
        super(properties);
    }

    @Override
    public Component getName(ItemStack stack) {
        TrackInfo info = stack.get(ModDataComponents.TRACK_INFO.get());
        if (info != null && !info.title().isBlank()) {
            return Component.translatable("item.create_more_music.pressed_disk.named", info.title());
        }
        return super.getName(stack);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltipComponents, TooltipFlag tooltipFlag) {
        TrackInfo info = stack.get(ModDataComponents.TRACK_INFO.get());
        if (info != null) {
            tooltipComponents.add(Component.translatable("tooltip.create_more_music.track_title", info.title())
                    .withStyle(ChatFormatting.GOLD));
            tooltipComponents.add(Component.translatable("tooltip.create_more_music.track_duration", info.formattedDuration())
                    .withStyle(ChatFormatting.AQUA));
            if (!info.fileName().isBlank()) {
                tooltipComponents.add(Component.translatable("tooltip.create_more_music.track_file", info.fileName())
                        .withStyle(ChatFormatting.DARK_GRAY));
            }
        } else {
            tooltipComponents.add(Component.translatable("tooltip.create_more_music.pressed_disk.empty")
                    .withStyle(ChatFormatting.RED));
        }
    }
}
