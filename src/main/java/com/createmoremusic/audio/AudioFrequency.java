package com.createmoremusic.audio;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.Optional;

/**
 * Matches frequency items strictly by Item + DataComponents.CUSTOM_NAME so renamed
 * items produce distinct audio channels.
 */
public record AudioFrequency(Item item, Optional<String> customName) {

    public static final AudioFrequency EMPTY = new AudioFrequency(Items.AIR, Optional.empty());

    public AudioFrequency {
        if (item == null || item == Items.AIR) {
            item = Items.AIR;
            customName = Optional.empty();
        } else {
            customName = customName == null ? Optional.empty() : customName.filter(s -> !s.isEmpty());
        }
    }

    public static AudioFrequency of(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return EMPTY;
        }
        Component name = stack.get(DataComponents.CUSTOM_NAME);
        Optional<String> nameStr = name != null ? Optional.of(name.getString()) : Optional.empty();
        return new AudioFrequency(stack.getItem(), nameStr);
    }

    public boolean isEmpty() {
        return item == Items.AIR;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(item);
        tag.putString("Item", id.toString());
        customName.ifPresent(s -> tag.putString("CustomName", s));
        return tag;
    }

    public static AudioFrequency load(CompoundTag tag) {
        if (!tag.contains("Item")) {
            return EMPTY;
        }
        ResourceLocation id = ResourceLocation.tryParse(tag.getString("Item"));
        if (id == null || !BuiltInRegistries.ITEM.containsKey(id)) {
            return EMPTY;
        }
        Item item = BuiltInRegistries.ITEM.get(id);
        Optional<String> name = tag.contains("CustomName") ? Optional.of(tag.getString("CustomName")) : Optional.empty();
        return new AudioFrequency(item, name);
    }
}
