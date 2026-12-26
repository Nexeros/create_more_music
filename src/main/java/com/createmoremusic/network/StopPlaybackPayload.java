package com.createmoremusic.network;

import com.createmoremusic.CreateMoreMusic;
import com.createmoremusic.audio.AudioNodeRef;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record StopPlaybackPayload(AudioNodeRef jukeboxRef) implements CustomPacketPayload {

    public static final Type<StopPlaybackPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CreateMoreMusic.MOD_ID, "stop_playback"));

    public static final StreamCodec<ByteBuf, StopPlaybackPayload> STREAM_CODEC = StreamCodec.composite(
            AudioNodeRef.STREAM_CODEC, StopPlaybackPayload::jukeboxRef,
            StopPlaybackPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
