package com.createmoremusic.network;

import com.createmoremusic.CreateMoreMusic;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.UUID;

public record UploadChunkPayload(UUID uploadId, int chunkIndex, byte[] data) implements CustomPacketPayload {

    public static final Type<UploadChunkPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CreateMoreMusic.MOD_ID, "upload_chunk"));

    public static final StreamCodec<ByteBuf, UploadChunkPayload> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, UploadChunkPayload::uploadId,
            ByteBufCodecs.VAR_INT, UploadChunkPayload::chunkIndex,
            ByteBufCodecs.byteArray(64 * 1024), UploadChunkPayload::data,
            UploadChunkPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
