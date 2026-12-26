package com.createmoremusic.storage;

import com.createmoremusic.CreateMoreMusic;
import com.createmoremusic.ModConfigs;
import com.createmoremusic.audio.AudioNodeRef;
import com.createmoremusic.audio.OggValidator;
import com.createmoremusic.block.LinkedJukeboxBlockEntity;
import com.createmoremusic.component.TrackInfo;
import com.createmoremusic.network.DownloadChunkPayload;
import com.createmoremusic.network.UploadStatusPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.network.PacketDistributor;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Manages server-side storage of validated .ogg audio tracks under
 * <world_dir>/create_more_music_tracks/<trackId>.ogg and chunked uploads/downloads.
 */
public final class ServerTrackStorage {

    public static final String TRACK_DIR_NAME = "create_more_music_tracks";
    public static final int CHUNK_SIZE = 32 * 1024;

    private static final class PendingUpload {
        final UUID playerId;
        final UUID uploadId;
        final String title;
        final String fileName;
        final int durationSeconds;
        final int totalSize;
        final int totalChunks;
        final AudioNodeRef jukeboxRef;
        final byte[][] chunks;
        int receivedChunks = 0;
        int receivedBytes = 0;

        PendingUpload(
                UUID playerId,
                UUID uploadId,
                String title,
                String fileName,
                int durationSeconds,
                int totalSize,
                int totalChunks,
                AudioNodeRef jukeboxRef
        ) {
            this.playerId = playerId;
            this.uploadId = uploadId;
            this.title = title;
            this.fileName = fileName;
            this.durationSeconds = durationSeconds;
            this.totalSize = totalSize;
            this.totalChunks = totalChunks;
            this.jukeboxRef = jukeboxRef;
            this.chunks = new byte[totalChunks][];
        }
    }

    private static final Map<UUID, PendingUpload> UPLOADS = new ConcurrentHashMap<>();

    private ServerTrackStorage() {
    }

    public static Path getTrackDirectory(MinecraftServer server) {
        Path dir = server.getWorldPath(LevelResource.ROOT).resolve(TRACK_DIR_NAME);
        try {
            Files.createDirectories(dir);
        } catch (IOException e) {
            CreateMoreMusic.LOGGER.error("Failed to create track storage directory {}", dir, e);
        }
        return dir;
    }

    public static Path getTrackFile(MinecraftServer server, UUID trackId) {
        return getTrackDirectory(server).resolve(trackId.toString() + ".ogg");
    }

    public static void beginUpload(
            ServerPlayer player,
            UUID uploadId,
            String title,
            String fileName,
            int durationSeconds,
            int totalSize,
            int totalChunks,
            AudioNodeRef jukeboxRef
    ) {
        int maxBytes = ModConfigs.SERVER.maxTrackSizeBytes();
        if (totalSize <= 4 || totalSize > maxBytes) {
            PacketDistributor.sendToPlayer(player, new UploadStatusPayload(
                    uploadId, true, false,
                    "File size exceeds server limit (" + ModConfigs.SERVER.maxTrackSizeMb.get() + " MB)."
            ));
            return;
        }
        int expectedChunks = (totalSize + CHUNK_SIZE - 1) / CHUNK_SIZE;
        if (totalChunks <= 0 || totalChunks != expectedChunks || totalChunks > 4096) {
            PacketDistributor.sendToPlayer(player, new UploadStatusPayload(uploadId, true, false, "Invalid chunk count."));
            return;
        }
        String cleanTitle = sanitizeTitle(title, fileName);
        String cleanFileName = sanitizeFileName(fileName);
        UPLOADS.put(uploadId, new PendingUpload(
                player.getUUID(), uploadId, cleanTitle, cleanFileName, Math.max(0, durationSeconds),
                totalSize, totalChunks, jukeboxRef
        ));
    }

    public static void receiveChunk(ServerPlayer player, UUID uploadId, int chunkIndex, byte[] data) {
        PendingUpload upload = UPLOADS.get(uploadId);
        if (upload == null || !upload.playerId.equals(player.getUUID())) {
            return;
        }
        if (chunkIndex < 0 || chunkIndex >= upload.totalChunks || data == null || data.length > CHUNK_SIZE) {
            UPLOADS.remove(uploadId);
            PacketDistributor.sendToPlayer(player, new UploadStatusPayload(uploadId, true, false, "Corrupted upload chunk."));
            return;
        }
        if (upload.chunks[chunkIndex] == null) {
            upload.chunks[chunkIndex] = data;
            upload.receivedChunks++;
            upload.receivedBytes += data.length;
        }
        if (upload.receivedBytes > upload.totalSize || upload.receivedBytes > ModConfigs.SERVER.maxTrackSizeBytes()) {
            UPLOADS.remove(uploadId);
            PacketDistributor.sendToPlayer(player, new UploadStatusPayload(uploadId, true, false, "Upload exceeded declared size."));
            return;
        }
        int pct = Math.min(99, (int) ((upload.receivedChunks * 100L) / upload.totalChunks));
        PacketDistributor.sendToPlayer(player, new UploadStatusPayload(uploadId, false, true, "Uploading... " + pct + "%"));
    }

    public static void completeUpload(ServerPlayer player, UUID uploadId) {
        PendingUpload upload = UPLOADS.remove(uploadId);
        if (upload == null || !upload.playerId.equals(player.getUUID())) {
            PacketDistributor.sendToPlayer(player, new UploadStatusPayload(uploadId, true, false, "Upload session expired."));
            return;
        }
        if (upload.receivedChunks != upload.totalChunks) {
            PacketDistributor.sendToPlayer(player, new UploadStatusPayload(uploadId, true, false, "Missing upload chunks."));
            return;
        }

        byte[] combined = new byte[upload.totalSize];
        int offset = 0;
        for (int i = 0; i < upload.totalChunks; i++) {
            byte[] part = upload.chunks[i];
            if (part == null || offset + part.length > combined.length) {
                PacketDistributor.sendToPlayer(player, new UploadStatusPayload(uploadId, true, false, "Upload assembly failed."));
                return;
            }
            System.arraycopy(part, 0, combined, offset, part.length);
            offset += part.length;
        }
        if (offset != upload.totalSize || !OggValidator.hasOggMagic(combined)) {
            PacketDistributor.sendToPlayer(player, new UploadStatusPayload(
                    uploadId, true, false, "Server rejected file: not a valid Ogg Vorbis (.ogg) stream."
            ));
            return;
        }

        ServerLevel dim = player.server.getLevel(upload.jukeboxRef.dimension());
        if (dim == null || upload.jukeboxRef.isOnContraption()) {
            PacketDistributor.sendToPlayer(player, new UploadStatusPayload(
                    uploadId, true, false, "Jukebox must be placed statically to burn a disk."
            ));
            return;
        }
        BlockEntity be = dim.getBlockEntity(upload.jukeboxRef.localPos());
        if (!(be instanceof LinkedJukeboxBlockEntity jukebox) || !jukebox.hasEmptyDiskInBurner()) {
            PacketDistributor.sendToPlayer(player, new UploadStatusPayload(
                    uploadId, true, false, "Insert an Empty Disk into the burner slot first."
            ));
            return;
        }

        UUID trackId = UUID.randomUUID();
        int duration = upload.durationSeconds > 0 ? upload.durationSeconds : OggValidator.estimateDurationSeconds(combined);
        Path target = getTrackFile(player.server, trackId);
        try {
            Files.write(target, combined, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
        } catch (IOException e) {
            CreateMoreMusic.LOGGER.error("Failed to write track {}", target, e);
            PacketDistributor.sendToPlayer(player, new UploadStatusPayload(uploadId, true, false, "Failed to save track on server."));
            return;
        }

        String finalFileName = upload.fileName.toLowerCase().endsWith(".ogg")
                ? upload.fileName
                : upload.fileName + ".ogg";
        TrackInfo info = new TrackInfo(trackId, upload.title, finalFileName, duration);
        if (!jukebox.completeBurn(info)) {
            try {
                Files.deleteIfExists(target);
            } catch (IOException ignored) {
            }
            PacketDistributor.sendToPlayer(player, new UploadStatusPayload(
                    uploadId, true, false, "Empty Disk was removed before burn completed."
            ));
            return;
        }

        CreateMoreMusic.LOGGER.info("Player {} burned track '{}' ({}, {}s, {} bytes)",
                player.getName().getString(), info.title(), trackId, duration, combined.length);
        PacketDistributor.sendToPlayer(player, new UploadStatusPayload(
                uploadId, true, true, "Disk burned! Press it with a Mechanical Press."
        ));
    }

    public static void sendTrackToPlayer(ServerPlayer player, UUID trackId) {
        Path file = getTrackFile(player.server, trackId);
        if (!Files.isRegularFile(file)) {
            CreateMoreMusic.LOGGER.warn("Player {} requested missing track {}", player.getName().getString(), trackId);
            return;
        }
        try {
            byte[] data = Files.readAllBytes(file);
            if (!OggValidator.hasOggMagic(data)) {
                CreateMoreMusic.LOGGER.warn("Refusing to stream invalid OGG track {}", trackId);
                return;
            }
            int totalChunks = (data.length + CHUNK_SIZE - 1) / CHUNK_SIZE;
            for (int i = 0; i < totalChunks; i++) {
                int start = i * CHUNK_SIZE;
                int end = Math.min(data.length, start + CHUNK_SIZE);
                byte[] chunk = Arrays.copyOfRange(data, start, end);
                PacketDistributor.sendToPlayer(player, new DownloadChunkPayload(trackId, i, totalChunks, chunk));
            }
        } catch (IOException e) {
            CreateMoreMusic.LOGGER.error("Failed to read track {} for streaming", trackId, e);
        }
    }

    public static void clearPlayerUploads(UUID playerId) {
        UPLOADS.entrySet().removeIf(e -> e.getValue().playerId.equals(playerId));
    }

    private static String sanitizeTitle(String title, String fallbackFileName) {
        String raw = title == null ? "" : title.trim();
        if (raw.isEmpty()) {
            String f = sanitizeFileName(fallbackFileName);
            int dot = f.lastIndexOf('.');
            raw = dot > 0 ? f.substring(0, dot) : f;
        }
        raw = raw.replaceAll("[\\r\\n\\t]", " ").trim();
        if (raw.length() > 64) {
            raw = raw.substring(0, 64);
        }
        return raw.isEmpty() ? "Untitled Track" : raw;
    }

    private static String sanitizeFileName(String fileName) {
        if (fileName == null || fileName.isBlank()) {
            return "track.ogg";
        }
        String base = fileName.replace('\\', '/');
        int slash = base.lastIndexOf('/');
        if (slash >= 0) {
            base = base.substring(slash + 1);
        }
        base = base.replaceAll("[^a-zA-Z0-9._ -]", "_").trim();
        if (base.length() > 80) {
            base = base.substring(0, 80);
        }
        return base.isEmpty() ? "track.ogg" : base;
    }
}
