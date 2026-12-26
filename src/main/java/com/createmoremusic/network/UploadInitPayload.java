package com.createmoremusic.network;

import com.createmoremusic.CreateMoreMusic;
import com.createmoremusic.audio.AudioNodeRef;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.UUID;

public record UploadInitPayload(
        UUID uploadId,
        String title,
        String fileName,
        int durationSeconds,
        int totalSize,
        int totalChunks,
        AudioNodeRef jukeboxRef
) implements CustomPacketPayload {

    public static final Type<UploadInitPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CreateMoreMusic.MOD_ID, "upload_init"));

    public static final StreamCodec<ByteBuf, UploadInitPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public UploadInitPayload decode(ByteBuf buf) {
            return new UploadInitPayload(
                    UUIDUtil.STREAM_CODEC.decode(buf),
                    ByteBufCodecs.STRING_UTF8.decode(buf),
                    ByteBufCodecs.STRING_UTF8.decode(buf),
                    ByteBufCodecs.VAR_INT.decode(buf),
                    ByteBufCodecs.INT.decode(buf),
                    ByteBufCodecs.VAR_INT.decode(buf),
                    AudioNodeRef.STREAM_CODEC.decode(buf)
            );
        }

        @Override
        public void encode(ByteBuf buf, UploadInitPayload value) {
            UUIDUtil.STREAM_CODEC.encode(buf, value.uploadId);
            ByteBufCodecs.STRING_UTF8.encode(buf, value.title);
            ByteBufCodecs.STRING_UTF8.encode(buf, value.fileName);
            ByteBufCodecs.VAR_INT.encode(buf, value.durationSeconds);
            ByteBufCodecs.INT.encode(buf, value.totalSize);
            ByteBufCodecs.VAR_INT.encode(buf, value.totalChunks);
            AudioNodeRef.STREAM_CODEC.encode(buf, value.jukeboxRef);
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
