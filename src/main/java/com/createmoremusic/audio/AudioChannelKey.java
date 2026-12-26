package com.createmoremusic.audio;

import com.simibubi.create.content.redstone.link.LinkBehaviour;
import com.simibubi.create.content.redstone.link.RedstoneLinkNetworkHandler;
import net.createmod.catnip.data.Couple;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;

/**
 * 2-slot frequency key (blue slot + red slot) mirroring Create's Couple<Frequency>,
 * but matching strictly by Item + DataComponents.CUSTOM_NAME.
 */
public record AudioChannelKey(AudioFrequency first, AudioFrequency second) {

    public static final AudioChannelKey EMPTY = new AudioChannelKey(AudioFrequency.EMPTY, AudioFrequency.EMPTY);

    public AudioChannelKey {
        if (first == null) first = AudioFrequency.EMPTY;
        if (second == null) second = AudioFrequency.EMPTY;
    }

    public static AudioChannelKey of(ItemStack firstStack, ItemStack secondStack) {
        return new AudioChannelKey(AudioFrequency.of(firstStack), AudioFrequency.of(secondStack));
    }

    public static AudioChannelKey fromLink(LinkBehaviour link) {
        if (link == null) {
            return EMPTY;
        }
        Couple<RedstoneLinkNetworkHandler.Frequency> key = link.getNetworkKey();
        return of(key.getFirst().getStack(), key.getSecond().getStack());
    }

    public static AudioChannelKey fromBlockEntityNbt(CompoundTag blockEntityData, HolderLookup.Provider registries) {
        if (blockEntityData == null) {
            return EMPTY;
        }
        ItemStack first = blockEntityData.contains("FrequencyFirst")
                ? ItemStack.parseOptional(registries, blockEntityData.getCompound("FrequencyFirst"))
                : ItemStack.EMPTY;
        ItemStack second = blockEntityData.contains("FrequencyLast")
                ? ItemStack.parseOptional(registries, blockEntityData.getCompound("FrequencyLast"))
                : ItemStack.EMPTY;
        return of(first, second);
    }

    public boolean isEmpty() {
        return first.isEmpty() && second.isEmpty();
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.put("First", first.save());
        tag.put("Second", second.save());
        return tag;
    }

    public static AudioChannelKey load(CompoundTag tag) {
        AudioFrequency f = tag.contains("First") ? AudioFrequency.load(tag.getCompound("First")) : AudioFrequency.EMPTY;
        AudioFrequency s = tag.contains("Second") ? AudioFrequency.load(tag.getCompound("Second")) : AudioFrequency.EMPTY;
        return new AudioChannelKey(f, s);
    }
}
