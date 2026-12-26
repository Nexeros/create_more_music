package com.createmoremusic.network;

import com.createmoremusic.CreateMoreMusic;
import com.createmoremusic.audio.AudioNodeRef;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.UUID;

public record PlaybackStatePayload(
        AudioNodeRef jukeboxRef,
        UUID trackId,
        long serverStartEpochMs,
        long elapsedMs,
        int durationSeconds,
        float volume,
        boolean loopSingle,
        List<AudioNodeRef> linkedSpeakers
) implements CustomPacketPayload {

    public static final Type<PlaybackStatePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CreateMoreMusic.MOD_ID, "playback_state"));

    private static final StreamCodec<ByteBuf, List<AudioNodeRef>> SPEAKER_LIST_CODEC =
            AudioNodeRef.STREAM_CODEC.apply(ByteBufCodecs.list());

    public static final StreamCodec<ByteBuf, PlaybackStatePayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public PlaybackStatePayload decode(ByteBuf buf) {
            return new PlaybackStatePayload(
                    AudioNodeRef.STREAM_CODEC.decode(buf),
                    UUIDUtil.STREAM_CODEC.decode(buf),
                    ByteBufCodecs.VAR_LONG.decode(buf),
                    ByteBufCodecs.VAR_LONG.decode(buf),
                    ByteBufCodecs.VAR_INT.decode(buf),
                    ByteBufCodecs.FLOAT.decode(buf),
                    ByteBufCodecs.BOOL.decode(buf),
                    SPEAKER_LIST_CODEC.decode(buf)
            );
        }

        @Override
        public void encode(ByteBuf buf, PlaybackStatePayload value) {
            AudioNodeRef.STREAM_CODEC.encode(buf, value.jukeboxRef);
            UUIDUtil.STREAM_CODEC.encode(buf, value.trackId);
            ByteBufCodecs.VAR_LONG.encode(buf, value.serverStartEpochMs);
            ByteBufCodecs.VAR_LONG.encode(buf, value.elapsedMs);
            ByteBufCodecs.VAR_INT.encode(buf, value.durationSeconds);
            ByteBufCodecs.FLOAT.encode(buf, value.volume);
            ByteBufCodecs.BOOL.encode(buf, value.loopSingle);
            SPEAKER_LIST_CODEC.encode(buf, value.linkedSpeakers);
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
