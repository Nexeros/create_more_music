package com.createmoremusic.client;

import com.createmoremusic.CreateMoreMusic;
import com.createmoremusic.audio.OggValidator;
import com.createmoremusic.network.DownloadChunkPayload;
import com.createmoremusic.network.RequestTrackPayload;
import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.network.PacketDistributor;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Caches downloaded .ogg tracks at <game_dir>/create_more_music_cache/<trackId>.ogg
 * so each track is downloaded from the server only once.
 */
public final class ClientTrackCache {

    private static final String CACHE_DIR_NAME = "create_more_music_cache";

    private static final class PendingDownload {
        final int totalChunks;
        final byte[][] chunks;
        int received = 0;

        PendingDownload(int totalChunks) {
            this.totalChunks = totalChunks;
            this.chunks = new byte[totalChunks][];
        }
    }

    private static final Map<UUID, PendingDownload> DOWNLOADS = new ConcurrentHashMap<>();
    private static final Set<UUID> REQUESTED = ConcurrentHashMap.newKeySet();

    private ClientTrackCache() {
    }

    public static Path getCacheDirectory() {
        Path dir = Minecraft.getInstance().gameDirectory.toPath().resolve(CACHE_DIR_NAME);
        try {
            Files.createDirectories(dir);
        } catch (IOException e) {
            CreateMoreMusic.LOGGER.error("Failed to create client track cache dir {}", dir, e);
        }
        return dir;
    }

    public static Path getCachedFile(UUID trackId) {
        return getCacheDirectory().resolve(trackId.toString() + ".ogg");
    }

    public static boolean isCached(UUID trackId) {
        Path file = getCachedFile(trackId);
        return Files.isRegularFile(file) && OggValidator.isOggFile(file);
    }

    public static void requestIfMissing(UUID trackId) {
        if (isCached(trackId)) {
            return;
        }
        if (REQUESTED.add(trackId)) {
            PacketDistributor.sendToServer(new RequestTrackPayload(trackId));
        }
    }

    public static void receiveChunk(DownloadChunkPayload payload) {
        UUID trackId = payload.trackId();
        if (payload.totalChunks() <= 0 || payload.chunkIndex() < 0 || payload.chunkIndex() >= payload.totalChunks()) {
            return;
        }
        PendingDownload pending = DOWNLOADS.computeIfAbsent(trackId, id -> new PendingDownload(payload.totalChunks()));
        if (pending.chunks[payload.chunkIndex()] == null) {
            pending.chunks[payload.chunkIndex()] = payload.data();
            pending.received++;
        }
        if (pending.received >= pending.totalChunks) {
            DOWNLOADS.remove(trackId);
            REQUESTED.remove(trackId);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            for (byte[] part : pending.chunks) {
                if (part == null) {
                    return;
                }
                out.writeBytes(part);
            }
            byte[] full = out.toByteArray();
            if (!OggValidator.hasOggMagic(full)) {
                CreateMoreMusic.LOGGER.warn("Downloaded track {} failed OggS validation.", trackId);
                return;
            }
            Path target = getCachedFile(trackId);
            try {
                Files.write(target, full, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE);
                ClientAudioEngine.onTrackCached(trackId);
            } catch (IOException e) {
                CreateMoreMusic.LOGGER.error("Failed to cache downloaded track {}", trackId, e);
            }
        }
    }

    public static void clearInFlight() {
        DOWNLOADS.clear();
        REQUESTED.clear();
    }
}
