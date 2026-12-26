package com.createmoremusic.network;

import com.createmoremusic.CreateMoreMusic;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.UUID;

public record UploadStatusPayload(
        UUID uploadId,
        boolean finished,
        boolean success,
        String message
) implements CustomPacketPayload {

    public static final Type<UploadStatusPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CreateMoreMusic.MOD_ID, "upload_status"));

    public static final StreamCodec<ByteBuf, UploadStatusPayload> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, UploadStatusPayload::uploadId,
            ByteBufCodecs.BOOL, UploadStatusPayload::finished,
            ByteBufCodecs.BOOL, UploadStatusPayload::success,
            ByteBufCodecs.STRING_UTF8, UploadStatusPayload::message,
            UploadStatusPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
