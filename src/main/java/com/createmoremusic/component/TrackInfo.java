package com.createmoremusic.component;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

import java.util.UUID;

public record TrackInfo(UUID trackId, String title, String fileName, int durationSeconds) {

    public static final Codec<TrackInfo> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            UUIDUtil.STRING_CODEC.fieldOf("track_id").forGetter(TrackInfo::trackId),
            Codec.STRING.fieldOf("title").forGetter(TrackInfo::title),
            Codec.STRING.fieldOf("file_name").forGetter(TrackInfo::fileName),
            Codec.INT.fieldOf("duration_seconds").forGetter(TrackInfo::durationSeconds)
    ).apply(instance, TrackInfo::new));

    public static final StreamCodec<ByteBuf, TrackInfo> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, TrackInfo::trackId,
            ByteBufCodecs.STRING_UTF8, TrackInfo::title,
            ByteBufCodecs.STRING_UTF8, TrackInfo::fileName,
            ByteBufCodecs.VAR_INT, TrackInfo::durationSeconds,
            TrackInfo::new
    );

    public String formattedDuration() {
        int clamped = Math.max(0, durationSeconds);
        int mins = clamped / 60;
        int secs = clamped % 60;
        return String.format("%d:%02d", mins, secs);
    }
}
