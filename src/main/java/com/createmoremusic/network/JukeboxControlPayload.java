package com.createmoremusic.network;

import com.createmoremusic.CreateMoreMusic;
import com.createmoremusic.audio.AudioNodeRef;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record JukeboxControlPayload(
        AudioNodeRef jukeboxRef,
        int actionOrdinal,
        int intArg
) implements CustomPacketPayload {

    public static final Type<JukeboxControlPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CreateMoreMusic.MOD_ID, "jukebox_control"));

    public static final StreamCodec<ByteBuf, JukeboxControlPayload> STREAM_CODEC = StreamCodec.composite(
            AudioNodeRef.STREAM_CODEC, JukeboxControlPayload::jukeboxRef,
            ByteBufCodecs.VAR_INT, JukeboxControlPayload::actionOrdinal,
            ByteBufCodecs.VAR_INT, JukeboxControlPayload::intArg,
            JukeboxControlPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
