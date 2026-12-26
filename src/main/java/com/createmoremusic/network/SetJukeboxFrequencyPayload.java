package com.createmoremusic.network;

import com.createmoremusic.CreateMoreMusic;
import com.createmoremusic.audio.AudioNodeRef;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

public record SetJukeboxFrequencyPayload(
        AudioNodeRef jukeboxRef,
        boolean firstSlot,
        ItemStack stack
) implements CustomPacketPayload {

    public static final Type<SetJukeboxFrequencyPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CreateMoreMusic.MOD_ID, "set_jukebox_frequency"));

    public static final StreamCodec<RegistryFriendlyByteBuf, SetJukeboxFrequencyPayload> STREAM_CODEC = StreamCodec.composite(
            AudioNodeRef.STREAM_CODEC, SetJukeboxFrequencyPayload::jukeboxRef,
            ByteBufCodecs.BOOL, SetJukeboxFrequencyPayload::firstSlot,
            ItemStack.OPTIONAL_STREAM_CODEC, SetJukeboxFrequencyPayload::stack,
            SetJukeboxFrequencyPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
