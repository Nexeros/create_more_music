package com.createmoremusic.network;

import com.createmoremusic.CreateMoreMusic;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.UUID;

public record UploadCompletePayload(UUID uploadId) implements CustomPacketPayload {

    public static final Type<UploadCompletePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CreateMoreMusic.MOD_ID, "upload_complete"));

    public static final StreamCodec<ByteBuf, UploadCompletePayload> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, UploadCompletePayload::uploadId,
            UploadCompletePayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
