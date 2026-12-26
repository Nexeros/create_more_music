package com.createmoremusic.block;

import com.createmoremusic.audio.AudioChannelKey;
import com.simibubi.create.content.redstone.link.LinkBehaviour;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueBoxTransform;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import org.apache.commons.lang3.tuple.Pair;

/**
 * Extends Create's LinkBehaviour (keeping LinkBehaviour.TYPE so Create's LinkHandler
 * and LinkRenderer handle right-click setting and blue/red box rendering natively),
 * while routing frequency changes strictly to our AudioNetworkManager instead of
 * transmitting redstone signals.
 */
public class AudioLinkBehaviour extends LinkBehaviour {

    private final Runnable onFrequencyChanged;

    public AudioLinkBehaviour(
            SmartBlockEntity be,
            Pair<ValueBoxTransform, ValueBoxTransform> slots,
            Runnable onFrequencyChanged
    ) {
        super(be, slots);
        this.onFrequencyChanged = onFrequencyChanged;
    }

    public static AudioLinkBehaviour create(SmartBlockEntity be, boolean directional, Runnable onFrequencyChanged) {
        Pair<ValueBoxTransform, ValueBoxTransform> slots = ValueBoxTransform.Dual.makeSlots(
                first -> new AudioLinkSlot(first, directional)
        );
        return new AudioLinkBehaviour(be, slots, onFrequencyChanged);
    }

    @Override
    public boolean isListening() {
        return false;
    }

    @Override
    public int getTransmittedStrength() {
        return 0;
    }

    @Override
    public void setReceivedStrength(int networkPower) {
        // Audio link never reacts to redstone link power directly
    }

    @Override
    public void notifySignalChange() {
        // No-op: never emit into Create's redstone link network
    }

    @Override
    public void setFrequency(boolean first, ItemStack stack) {
        super.setFrequency(first, stack);
        if (getWorld() != null && !getWorld().isClientSide) {
            com.simibubi.create.Create.REDSTONE_LINK_NETWORK_HANDLER.removeFromNetwork(getWorld(), this);
            if (onFrequencyChanged != null) {
                onFrequencyChanged.run();
            }
        }
    }

    @Override
    public void read(CompoundTag nbt, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(nbt, registries, clientPacket);
        if (!clientPacket && onFrequencyChanged != null && getWorld() != null && !getWorld().isClientSide) {
            onFrequencyChanged.run();
        }
    }

    @Override
    public void initialize() {
        // Skip super.initialize() registering into RedstoneLinkNetworkHandler; only mark initialized
        this.newPosition = true;
    }

    @Override
    public void unload() {
        // Skip super.unload() removing from RedstoneLinkNetworkHandler
    }

    public AudioChannelKey getAudioChannelKey() {
        return AudioChannelKey.fromLink(this);
    }

    public ItemStack getFirstStack() {
        return getNetworkKey().getFirst().getStack().copy();
    }

    public ItemStack getSecondStack() {
        return getNetworkKey().getSecond().getStack().copy();
    }
}
