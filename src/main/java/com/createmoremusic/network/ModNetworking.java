package com.createmoremusic.network;

import com.createmoremusic.CreateMoreMusic;
import com.createmoremusic.block.LinkedJukeboxBlockEntity;
import com.createmoremusic.storage.ServerTrackStorage;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.function.Consumer;

public final class ModNetworking {

    // Populated strictly on Dist.CLIENT by ClientSetup to guarantee zero server-side client classloading.
    public static Consumer<UploadStatusPayload> clientUploadStatusHandler = p -> {};
    public static Consumer<DownloadChunkPayload> clientDownloadChunkHandler = p -> {};
    public static Consumer<PlaybackStatePayload> clientPlaybackStateHandler = p -> {};
    public static Consumer<StopPlaybackPayload> clientStopPlaybackHandler = p -> {};

    private ModNetworking() {
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar(CreateMoreMusic.MOD_ID).versioned("1");

        // C2S
        registrar.playToServer(UploadInitPayload.TYPE, UploadInitPayload.STREAM_CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> {
                    if (ctx.player() instanceof ServerPlayer sp) {
                        ServerTrackStorage.beginUpload(
                                sp, payload.uploadId(), payload.title(), payload.fileName(),
                                payload.durationSeconds(), payload.totalSize(), payload.totalChunks(),
                                payload.jukeboxRef()
                        );
                    }
                }));

        registrar.playToServer(UploadChunkPayload.TYPE, UploadChunkPayload.STREAM_CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> {
                    if (ctx.player() instanceof ServerPlayer sp) {
                        ServerTrackStorage.receiveChunk(sp, payload.uploadId(), payload.chunkIndex(), payload.data());
                    }
                }));

        registrar.playToServer(UploadCompletePayload.TYPE, UploadCompletePayload.STREAM_CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> {
                    if (ctx.player() instanceof ServerPlayer sp) {
                        ServerTrackStorage.completeUpload(sp, payload.uploadId());
                    }
                }));

        registrar.playToServer(RequestTrackPayload.TYPE, RequestTrackPayload.STREAM_CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> {
                    if (ctx.player() instanceof ServerPlayer sp) {
                        ServerTrackStorage.sendTrackToPlayer(sp, payload.trackId());
                    }
                }));

        registrar.playToServer(JukeboxControlPayload.TYPE, JukeboxControlPayload.STREAM_CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> {
                    if (ctx.player() instanceof ServerPlayer sp && !payload.jukeboxRef().isOnContraption()) {
                        ServerLevel dim = sp.server.getLevel(payload.jukeboxRef().dimension());
                        if (dim == null || !dim.isLoaded(payload.jukeboxRef().localPos())) {
                            return;
                        }
                        if (sp.distanceToSqr(
                                payload.jukeboxRef().localPos().getX() + 0.5,
                                payload.jukeboxRef().localPos().getY() + 0.5,
                                payload.jukeboxRef().localPos().getZ() + 0.5) > 64.0) {
                            return;
                        }
                        BlockEntity be = dim.getBlockEntity(payload.jukeboxRef().localPos());
                        if (be instanceof LinkedJukeboxBlockEntity jukebox) {
                            jukebox.handleControl(
                                    LinkedJukeboxBlockEntity.ControlAction.byOrdinal(payload.actionOrdinal()),
                                    payload.intArg()
                            );
                        }
                    }
                }));

        registrar.playToServer(SetJukeboxFrequencyPayload.TYPE, SetJukeboxFrequencyPayload.STREAM_CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> {
                    if (ctx.player() instanceof ServerPlayer sp && !payload.jukeboxRef().isOnContraption()) {
                        ServerLevel dim = sp.server.getLevel(payload.jukeboxRef().dimension());
                        if (dim == null || !dim.isLoaded(payload.jukeboxRef().localPos())) {
                            return;
                        }
                        if (sp.distanceToSqr(
                                payload.jukeboxRef().localPos().getX() + 0.5,
                                payload.jukeboxRef().localPos().getY() + 0.5,
                                payload.jukeboxRef().localPos().getZ() + 0.5) > 64.0) {
                            return;
                        }
                        BlockEntity be = dim.getBlockEntity(payload.jukeboxRef().localPos());
                        if (be instanceof LinkedJukeboxBlockEntity jukebox) {
                            jukebox.setFrequencyFromGui(payload.firstSlot(), payload.stack());
                        }
                    }
                }));

        // S2C
        registrar.playToClient(UploadStatusPayload.TYPE, UploadStatusPayload.STREAM_CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> clientUploadStatusHandler.accept(payload)));

        registrar.playToClient(DownloadChunkPayload.TYPE, DownloadChunkPayload.STREAM_CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> clientDownloadChunkHandler.accept(payload)));

        registrar.playToClient(PlaybackStatePayload.TYPE, PlaybackStatePayload.STREAM_CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> clientPlaybackStateHandler.accept(payload)));

        registrar.playToClient(StopPlaybackPayload.TYPE, StopPlaybackPayload.STREAM_CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> clientStopPlaybackHandler.accept(payload)));
    }
}
