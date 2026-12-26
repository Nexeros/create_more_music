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
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Stream;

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

    private static final boolean IS_WINDOWS =
            System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");

    private static final AtomicBoolean BUSY = new AtomicBoolean(false);
    private static volatile String statusText = "";
    private static volatile int statusColor = 0xCCCCCC;
    private static volatile UUID activeUploadId = null;
    private static volatile Path cachedFfmpegPath = null;

    public record ConversionResult(boolean success, boolean ffmpegMissing, String message) {
    }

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
                ConversionResult result = convertWithFfmpegDetailed(inputFile, tempOgg);
                if (!result.success()) {
                    setStatus(result.message(), 0xFF5555);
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
        return convertWithFfmpegDetailed(input, outputOgg).success();
    }

    public static ConversionResult convertWithFfmpegDetailed(Path input, Path outputOgg) {
        Path resolved = resolveFfmpegExecutable();
        String executable = resolved != null ? resolved.toAbsolutePath().toString() : "ffmpeg";

        List<String> command = new ArrayList<>();
        if (IS_WINDOWS) {
            String lower = executable.toLowerCase(Locale.ROOT);
            if (lower.endsWith(".cmd") || lower.endsWith(".bat")) {
                command.add("cmd.exe");
                command.add("/c");
            }
        }
        command.add(executable);
        command.add("-y");
        command.add("-i");
        command.add(input.toAbsolutePath().toString());
        // Strip embedded album art/video streams so .mp3/.flac cover images never break .ogg muxing
        command.add("-vn");
        command.add("-map");
        command.add("0:a:0");
        command.add("-ac");
        command.add("1");
        command.add("-ar");
        command.add("44100");
        command.add("-c:a");
        command.add("libvorbis");
        command.add("-q:a");
        command.add("5");
        command.add(outputOgg.toAbsolutePath().toString());

        Process process = null;
        try {
            ProcessBuilder pb = new ProcessBuilder(command);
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
                    CreateMoreMusic.LOGGER.warn("ffmpeg ({}) exited with code {}: {}",
                            executable, exit, logBuf.toString(StandardCharsets.UTF_8));
                    return new ConversionResult(false, false,
                            "FFmpeg conversion failed — check latest.log or select an .ogg file.");
                }
                if (Files.isRegularFile(outputOgg) && OggValidator.isOggFile(outputOgg)) {
                    return new ConversionResult(true, false, "Converted");
                }
                return new ConversionResult(false, false,
                        "FFmpeg conversion failed — output was not valid .ogg.");
            }
        } catch (IOException e) {
            cachedFfmpegPath = null;
            CreateMoreMusic.LOGGER.warn("ffmpeg not found or failed to launch ({}): {}", executable, e.getMessage());
            return new ConversionResult(false, true,
                    "FFmpeg not found — please select an .ogg file or install ffmpeg.");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            if (process != null) {
                process.destroyForcibly();
            }
            return new ConversionResult(false, false, "Conversion cancelled.");
        }
    }

    /**
     * Resolves ffmpeg reliably across Windows (including launchers with stale PATH),
     * macOS, and Linux. Checks explicit client config, game dir drop-ins, process PATH,
     * common install locations, and Windows Registry PATH / where.exe.
     */
    public static Path resolveFfmpegExecutable() {
        // 1. Explicit client config override
        String configured = readConfiguredFfmpegPath();
        if (!configured.isEmpty()) {
            Path cfgPath = toExistingExecutable(configured);
            if (cfgPath != null) {
                cachedFfmpegPath = cfgPath;
                return cfgPath;
            }
        }

        // 2. Cached detection (if still present)
        Path cached = cachedFfmpegPath;
        if (cached != null && Files.isRegularFile(cached)) {
            return cached;
        }

        List<String> names = IS_WINDOWS
                ? List.of("ffmpeg.exe", "ffmpeg.cmd", "ffmpeg.bat")
                : List.of("ffmpeg");

        // 3. Game directory drop-ins (easy portable setup for players)
        Path gameDir = safeGetGameDirectory();
        if (gameDir != null) {
            for (String n : names) {
                Path found = firstExisting(
                        gameDir.resolve(n),
                        gameDir.resolve("ffmpeg").resolve("bin").resolve(n),
                        gameDir.resolve("ffmpeg").resolve(n),
                        gameDir.resolve("create_more_music_cache").resolve(n)
                );
                if (found != null) {
                    cachedFfmpegPath = found;
                    return found;
                }
            }
        }

        // 4. Current process PATH (handles quotes on Windows entries cleanly)
        Path fromPath = searchPathVariable(System.getenv("PATH"), names);
        if (fromPath != null) {
            cachedFfmpegPath = fromPath;
            return fromPath;
        }

        // 5. OS-specific standard install directories
        if (IS_WINDOWS) {
            Path winFound = findFfmpegOnWindows(names);
            if (winFound != null) {
                cachedFfmpegPath = winFound;
                return winFound;
            }
        } else {
            String home = System.getProperty("user.home", "");
            Path unixFound = firstExisting(
                    Path.of("/opt/homebrew/bin/ffmpeg"),
                    Path.of("/usr/local/bin/ffmpeg"),
                    Path.of("/usr/bin/ffmpeg"),
                    Path.of("/bin/ffmpeg"),
                    home.isEmpty() ? null : Path.of(home, ".local", "bin", "ffmpeg")
            );
            if (unixFound != null) {
                cachedFfmpegPath = unixFound;
                return unixFound;
            }
        }

        return null;
    }

    private static Path findFfmpegOnWindows(List<String> names) {
        String localAppData = System.getenv("LOCALAPPDATA");
        String userProfile = System.getProperty("user.home", System.getenv("USERPROFILE"));
        String programData = System.getenv("ProgramData");
        String programFiles = System.getenv("ProgramFiles");
        String programFilesX86 = System.getenv("ProgramFiles(x86)");

        List<Path> candidates = new ArrayList<>();
        if (localAppData != null && !localAppData.isBlank()) {
            candidates.add(Path.of(localAppData, "Microsoft", "WinGet", "Links", "ffmpeg.exe"));
        }
        if (userProfile != null && !userProfile.isBlank()) {
            candidates.add(Path.of(userProfile, "scoop", "shims", "ffmpeg.exe"));
            candidates.add(Path.of(userProfile, "scoop", "apps", "ffmpeg", "current", "bin", "ffmpeg.exe"));
            candidates.add(Path.of(userProfile, "ffmpeg", "bin", "ffmpeg.exe"));
            candidates.add(Path.of(userProfile, "ffmpeg", "ffmpeg.exe"));
        }
        if (programData != null && !programData.isBlank()) {
            candidates.add(Path.of(programData, "chocolatey", "bin", "ffmpeg.exe"));
        }
        candidates.add(Path.of("C:\\ffmpeg\\bin\\ffmpeg.exe"));
        candidates.add(Path.of("C:\\ffmpeg\\ffmpeg.exe"));
        if (programFiles != null && !programFiles.isBlank()) {
            candidates.add(Path.of(programFiles, "ffmpeg", "bin", "ffmpeg.exe"));
            candidates.add(Path.of(programFiles, "ffmpeg", "ffmpeg.exe"));
        }
        if (programFilesX86 != null && !programFilesX86.isBlank()) {
            candidates.add(Path.of(programFilesX86, "ffmpeg", "bin", "ffmpeg.exe"));
        }
        for (Path p : candidates) {
            if (Files.isRegularFile(p)) {
                return p;
            }
        }

        // Bounded scan of WinGet Packages directory for Gyan.FFmpeg / BtbN.FFmpeg builds
        if (localAppData != null && !localAppData.isBlank()) {
            Path wingetPkgs = Path.of(localAppData, "Microsoft", "WinGet", "Packages");
            if (Files.isDirectory(wingetPkgs)) {
                try (Stream<Path> dirs = Files.list(wingetPkgs)) {
                    for (Path pkgDir : dirs.toList()) {
                        String pkgName = pkgDir.getFileName().toString().toLowerCase(Locale.ROOT);
                        if (!pkgName.contains("ffmpeg")) {
                            continue;
                        }
                        try (Stream<Path> walk = Files.walk(pkgDir, 4)) {
                            Path found = walk
                                    .filter(p -> p.getFileName() != null
                                            && p.getFileName().toString().equalsIgnoreCase("ffmpeg.exe")
                                            && Files.isRegularFile(p))
                                    .findFirst()
                                    .orElse(null);
                            if (found != null) {
                                return found;
                            }
                        } catch (IOException ignored) {
                        }
                    }
                } catch (IOException ignored) {
                }
            }
        }

        // Fresh Windows Registry PATH (catches ffmpeg added after launcher started!)
        for (String regKey : List.of(
                "HKCU\\Environment",
                "HKLM\\SYSTEM\\CurrentControlSet\\Control\\Session Manager\\Environment"
        )) {
            String regPath = queryWindowsRegistryPath(regKey);
            Path found = searchPathVariable(regPath, names);
            if (found != null) {
                return found;
            }
        }

        // Final fallback via where.exe
        try {
            Process p = new ProcessBuilder("where.exe", "ffmpeg").redirectErrorStream(true).start();
            String output = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            if (p.waitFor() == 0) {
                for (String line : output.split("\\R")) {
                    Path candidate = toExistingExecutable(line.trim());
                    if (candidate != null) {
                        return candidate;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static String queryWindowsRegistryPath(String regKey) {
        try {
            Process p = new ProcessBuilder("reg", "query", regKey, "/v", "Path")
                    .redirectErrorStream(true)
                    .start();
            String output = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            if (p.waitFor() != 0) {
                return "";
            }
            for (String line : output.split("\\R")) {
                String trimmed = line.trim();
                if (trimmed.toLowerCase(Locale.ROOT).startsWith("path")) {
                    int idx = trimmed.indexOf("REG_");
                    if (idx >= 0) {
                        String afterType = trimmed.substring(idx).replaceFirst("^REG_\\S+\\s+", "");
                        return afterType.trim();
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return "";
    }

    private static Path searchPathVariable(String pathVar, List<String> names) {
        if (pathVar == null || pathVar.isBlank()) {
            return null;
        }
        for (String entry : pathVar.split(File.pathSeparator)) {
            String cleaned = entry.trim();
            if (cleaned.startsWith("\"") && cleaned.endsWith("\"") && cleaned.length() >= 2) {
                cleaned = cleaned.substring(1, cleaned.length() - 1).trim();
            }
            if (cleaned.isEmpty()) {
                continue;
            }
            try {
                Path dir = Path.of(cleaned);
                if (!Files.isDirectory(dir)) {
                    continue;
                }
                for (String name : names) {
                    Path candidate = dir.resolve(name);
                    if (Files.isRegularFile(candidate)) {
                        return candidate;
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    private static Path toExistingExecutable(String rawPath) {
        if (rawPath == null || rawPath.isBlank()) {
            return null;
        }
        String cleaned = rawPath.trim();
        if (cleaned.startsWith("\"") && cleaned.endsWith("\"") && cleaned.length() >= 2) {
            cleaned = cleaned.substring(1, cleaned.length() - 1).trim();
        }
        try {
            Path p = Path.of(cleaned);
            return Files.isRegularFile(p) ? p : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Path firstExisting(Path... paths) {
        for (Path p : paths) {
            if (p != null && Files.isRegularFile(p)) {
                return p;
            }
        }
        return null;
    }

    private static String readConfiguredFfmpegPath() {
        try {
            return ModConfigs.CLIENT.ffmpegPath.get().trim();
        } catch (Throwable ignored) {
            return "";
        }
    }

    private static Path safeGetGameDirectory() {
        try {
            Minecraft mc = Minecraft.getInstance();
            return (mc != null && mc.gameDirectory != null) ? mc.gameDirectory.toPath() : null;
        } catch (Throwable ignored) {
            return null;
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
