package com.createmoremusic.network;

import com.createmoremusic.CreateMoreMusic;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.UUID;

public record DownloadChunkPayload(
        UUID trackId,
        int chunkIndex,
        int totalChunks,
        byte[] data
) implements CustomPacketPayload {

    public static final Type<DownloadChunkPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CreateMoreMusic.MOD_ID, "download_chunk"));

    public static final StreamCodec<ByteBuf, DownloadChunkPayload> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, DownloadChunkPayload::trackId,
            ByteBufCodecs.VAR_INT, DownloadChunkPayload::chunkIndex,
            ByteBufCodecs.VAR_INT, DownloadChunkPayload::totalChunks,
            ByteBufCodecs.byteArray(64 * 1024), DownloadChunkPayload::data,
            DownloadChunkPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
