package com.createmoremusic.client;

import com.createmoremusic.CreateMoreMusic;
import com.createmoremusic.ModConfigs;
import com.createmoremusic.audio.AudioNodeRef;
import com.createmoremusic.audio.OggValidator;
import com.createmoremusic.network.UploadChunkPayload;
import com.createmoremusic.network.UploadCompletePayload;
import com.createmoremusic.network.UploadInitPayload;
import com.createmoremusic.network.UploadStatusPayload;
import com.createmoremusic.storage.ServerTrackStorage;
import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.PointerBuffer;
import org.lwjgl.stb.STBVorbis;
import org.lwjgl.stb.STBVorbisInfo;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.util.tinyfd.TinyFileDialogs;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Client-side native OS file picker (LWJGL TinyFileDialogs), async ffmpeg conversion
 * to mono 44.1kHz Vorbis .ogg, and 32 KB chunked upload to the server.
 */
public final class ClientAudioUploader {

    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "CreateMoreMusic-Uploader");
        t.setDaemon(true);
        return t;
    });

    private static final AtomicBoolean BUSY = new AtomicBoolean(false);
    private static volatile String statusText = "";
    private static volatile int statusColor = 0xCCCCCC;
    private static volatile UUID activeUploadId = null;

    private ClientAudioUploader() {
    }

    public static boolean isBusy() {
        return BUSY.get();
    }

    public static String getStatusText() {
        return statusText;
    }

    public static int getStatusColor() {
        return statusColor;
    }

    public static void setStatus(String text, int color) {
        statusText = text;
        statusColor = color;
    }

    public static void onServerStatus(UploadStatusPayload payload) {
        if (activeUploadId != null && !activeUploadId.equals(payload.uploadId())) {
            return;
        }
        if (payload.finished()) {
            setStatus(payload.message(), payload.success() ? 0x55FF55 : 0xFF5555);
            activeUploadId = null;
            BUSY.set(false);
        } else {
            setStatus(payload.message(), 0xFFD966);
        }
    }

    public static void startPickAndUpload(AudioNodeRef jukeboxRef, String desiredTitle) {
        if (!BUSY.compareAndSet(false, true)) {
            return;
        }
        setStatus("Opening file picker...", 0xFFD966);
        WORKER.submit(() -> runWorkflow(jukeboxRef, desiredTitle));
    }

    private static void runWorkflow(AudioNodeRef jukeboxRef, String desiredTitle) {
        Path tempOgg = null;
        try {
            String selectedPath = openFilePicker();
            if (selectedPath == null || selectedPath.isBlank()) {
                setStatus("File selection cancelled.", 0xCCCCCC);
                BUSY.set(false);
                return;
            }
            Path inputFile = Path.of(selectedPath);
            if (!Files.isRegularFile(inputFile)) {
                setStatus("Selected file could not be read.", 0xFF5555);
                BUSY.set(false);
                return;
            }
            String fileName = inputFile.getFileName().toString();
            String lower = fileName.toLowerCase(Locale.ROOT);
            Path oggPath;

            if (lower.endsWith(".ogg")) {
                if (!OggValidator.isOggFile(inputFile)) {
                    setStatus("Selected file is not a valid Ogg Vorbis (.ogg) file.", 0xFF5555);
                    BUSY.set(false);
                    return;
                }
                oggPath = inputFile;
            } else if (lower.endsWith(".mp3") || lower.endsWith(".wav") || lower.endsWith(".flac")) {
                setStatus("Converting...", 0xFFD966);
                tempOgg = Files.createTempFile("cmm_convert_", ".ogg");
                boolean converted = convertWithFfmpeg(inputFile, tempOgg);
                if (!converted) {
                    setStatus("FFmpeg not found — please select an .ogg file or install ffmpeg.", 0xFF5555);
                    BUSY.set(false);
                    return;
                }
                oggPath = tempOgg;
            } else {
                setStatus("Unsupported format. Use .ogg, .mp3, .wav, or .flac.", 0xFF5555);
                BUSY.set(false);
                return;
            }

            byte[] oggBytes = Files.readAllBytes(oggPath);
            if (!OggValidator.hasOggMagic(oggBytes)) {
                setStatus("Converted audio is not a valid .ogg stream.", 0xFF5555);
                BUSY.set(false);
                return;
            }

            int maxMb = 15;
            try {
                maxMb = ModConfigs.SERVER.maxTrackSizeMb.get();
            } catch (Throwable ignored) {
                // Server config not synced yet in edge cases; server enforces authoritative cap
            }
            if (oggBytes.length > maxMb * 1024 * 1024) {
                setStatus("Converted .ogg exceeds server size limit (" + maxMb + " MB).", 0xFF5555);
                BUSY.set(false);
                return;
            }

            int durationSeconds = measureOggDurationSeconds(oggBytes);
            String title = (desiredTitle == null || desiredTitle.isBlank())
                    ? stripExtension(fileName)
                    : desiredTitle.trim();

            UUID uploadId = UUID.randomUUID();
            activeUploadId = uploadId;
            int chunkSize = ServerTrackStorage.CHUNK_SIZE;
            int totalChunks = (oggBytes.length + chunkSize - 1) / chunkSize;
            setStatus("Uploading... 0%", 0xFFD966);

            Minecraft mc = Minecraft.getInstance();
            mc.execute(() -> PacketDistributor.sendToServer(new UploadInitPayload(
                    uploadId, title, fileName, durationSeconds, oggBytes.length, totalChunks, jukeboxRef
            )));

            for (int i = 0; i < totalChunks; i++) {
                int start = i * chunkSize;
                int end = Math.min(oggBytes.length, start + chunkSize);
                byte[] chunk = Arrays.copyOfRange(oggBytes, start, end);
                int chunkIndex = i;
                mc.execute(() -> PacketDistributor.sendToServer(new UploadChunkPayload(uploadId, chunkIndex, chunk)));
                // Small pacing delay avoids flooding the client outbound Netty buffer on large files
                if (i % 4 == 3) {
                    Thread.sleep(5L);
                }
                int pct = Math.min(99, (int) (((i + 1) * 100L) / totalChunks));
                setStatus("Uploading... " + pct + "%", 0xFFD966);
            }

            mc.execute(() -> PacketDistributor.sendToServer(new UploadCompletePayload(uploadId)));
        } catch (Throwable t) {
            CreateMoreMusic.LOGGER.error("Audio upload failed", t);
            setStatus("Upload failed: " + t.getMessage(), 0xFF5555);
            activeUploadId = null;
            BUSY.set(false);
        } finally {
            if (tempOgg != null) {
                try {
                    Files.deleteIfExists(tempOgg);
                } catch (IOException ignored) {
                }
            }
        }
    }

    private static String openFilePicker() {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            PointerBuffer filters = stack.mallocPointer(4);
            filters.put(stack.UTF8("*.ogg"));
            filters.put(stack.UTF8("*.mp3"));
            filters.put(stack.UTF8("*.wav"));
            filters.put(stack.UTF8("*.flac"));
            filters.flip();
            return TinyFileDialogs.tinyfd_openFileDialog(
                    "Select Audio File",
                    "",
                    filters,
                    "Audio Files (*.ogg, *.mp3, *.wav, *.flac)",
                    false
            );
        }
    }

    public static boolean convertWithFfmpeg(Path input, Path outputOgg) {
        Process process = null;
        try {
            ProcessBuilder pb = new ProcessBuilder(
                    "ffmpeg", "-y",
                    "-i", input.toAbsolutePath().toString(),
                    "-ac", "1",
                    "-ar", "44100",
                    "-c:a", "libvorbis",
                    "-q:a", "5",
                    outputOgg.toAbsolutePath().toString()
            );
            pb.redirectErrorStream(true);
            process = pb.start();
            // Drain output so ffmpeg never blocks on full stdout/stderr buffer
            try (InputStream in = process.getInputStream()) {
                byte[] buf = new byte[1024];
                ByteArrayOutputStream logBuf = new ByteArrayOutputStream();
                int read;
                while ((read = in.read(buf)) != -1) {
                    if (logBuf.size() < 4096) {
                        logBuf.write(buf, 0, Math.min(read, 4096 - logBuf.size()));
                    }
                }
                int exit = process.waitFor();
                if (exit != 0) {
                    CreateMoreMusic.LOGGER.warn("ffmpeg exited with code {}: {}", exit, logBuf);
                    return false;
                }
                return Files.isRegularFile(outputOgg) && OggValidator.isOggFile(outputOgg);
            }
        } catch (IOException e) {
            CreateMoreMusic.LOGGER.warn("ffmpeg not found or failed to launch: {}", e.getMessage());
            return false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            if (process != null) {
                process.destroyForcibly();
            }
            return false;
        }
    }

    private static int measureOggDurationSeconds(byte[] oggBytes) {
        ByteBuffer nativeBuf = MemoryUtil.memAlloc(oggBytes.length);
        try (MemoryStack stack = MemoryStack.stackPush()) {
            nativeBuf.put(oggBytes).flip();
            IntBuffer err = stack.mallocInt(1);
            long decoder = STBVorbis.stb_vorbis_open_memory(nativeBuf, err, null);
            if (decoder == 0L) {
                return OggValidator.estimateDurationSeconds(oggBytes);
            }
            try {
                STBVorbisInfo info = STBVorbisInfo.malloc(stack);
                STBVorbis.stb_vorbis_get_info(decoder, info);
                int sampleRate = info.sample_rate();
                int samples = STBVorbis.stb_vorbis_stream_length_in_samples(decoder);
                if (sampleRate > 0 && samples > 0) {
                    return Math.max(1, Math.round((float) samples / sampleRate));
                }
            } finally {
                STBVorbis.stb_vorbis_close(decoder);
            }
        } catch (Throwable ignored) {
        } finally {
            MemoryUtil.memFree(nativeBuf);
        }
        return OggValidator.estimateDurationSeconds(oggBytes);
    }

    private static String stripExtension(String name) {
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }
}
