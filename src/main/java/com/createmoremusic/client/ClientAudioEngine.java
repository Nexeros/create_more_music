package com.createmoremusic.client;

import com.createmoremusic.CreateMoreMusic;
import com.createmoremusic.ModConfigs;
import com.createmoremusic.audio.AudioNodeRef;
import com.createmoremusic.audio.SpatialAudioBlender;
import com.createmoremusic.compat.AeronauticsCompat;
import com.createmoremusic.network.PlaybackStatePayload;
import com.createmoremusic.network.StopPlaybackPayload;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.AL11;
import org.lwjgl.openal.ALC10;
import org.lwjgl.stb.STBVorbis;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.system.libc.LibCStdlib;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.ShortBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Synchronized OpenAL + STBVorbis client audio engine.
 * Allocates strictly ONE OpenAL source per active Linked Jukebox channel and smoothly
 * blends its listener-relative L/R direction and gain across all linked speakers.
 */
public final class ClientAudioEngine {

    private static final double SMOOTH_TIME_CONSTANT_SEC = 0.06;

    private static final ExecutorService DECODER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "CreateMoreMusic-Decoder");
        t.setDaemon(true);
        return t;
    });

    private static final class DecodedPcm {
        final UUID trackId;
        final int sampleRate;
        final ShortBuffer monoPcm;

        DecodedPcm(UUID trackId, int sampleRate, ShortBuffer monoPcm) {
            this.trackId = trackId;
            this.sampleRate = sampleRate;
            this.monoPcm = monoPcm;
        }
    }

    private static final class ActiveChannel {
        final AudioNodeRef jukeboxRef;
        UUID trackId;
        long localAnchorEpochMs; // Client-clock equivalent of serverStartEpochMs (avoids clock skew!)
        int durationSeconds;
        float volume;
        boolean loopSingle;
        List<AudioNodeRef> linkedSpeakers;

        int sourceId = 0;
        int bufferId = 0;
        boolean decoding = false;
        boolean ready = false;
        boolean started = false;

        // Per-frame exponential smoothing state (listener-relative unit direction + gain)
        boolean hasSmoothed = false;
        float smoothX = 0.0f;
        float smoothY = 0.0f;
        float smoothZ = -1.0f;
        float smoothGain = 0.0f;
        long lastUpdateNanos = 0L;

        ActiveChannel(PlaybackStatePayload payload) {
            this.jukeboxRef = payload.jukeboxRef();
            updateFrom(payload);
        }

        void updateFrom(PlaybackStatePayload payload) {
            boolean trackChanged = this.trackId == null || !this.trackId.equals(payload.trackId());
            this.trackId = payload.trackId();
            this.localAnchorEpochMs = System.currentTimeMillis() - Math.max(0L, payload.elapsedMs());
            this.durationSeconds = payload.durationSeconds();
            this.volume = payload.volume();
            this.loopSingle = payload.loopSingle();
            this.linkedSpeakers = payload.linkedSpeakers();
            if (trackChanged) {
                ready = false;
                started = false;
                decoding = false;
                hasSmoothed = false;
                releaseOpenAL();
            } else if (sourceId != 0 && ready) {
                AL10.alSourcei(sourceId, AL10.AL_LOOPING, loopSingle ? AL10.AL_TRUE : AL10.AL_FALSE);
            }
        }

        void releaseOpenAL() {
            if (ALC10.alcGetCurrentContext() == 0L) {
                sourceId = 0;
                bufferId = 0;
                return;
            }
            if (sourceId != 0) {
                if (AL10.alIsSource(sourceId)) {
                    AL10.alSourceStop(sourceId);
                    AL10.alSourcei(sourceId, AL10.AL_BUFFER, 0);
                    AL10.alDeleteSources(sourceId);
                }
                sourceId = 0;
            }
            if (bufferId != 0) {
                if (AL10.alIsBuffer(bufferId)) {
                    AL10.alDeleteBuffers(bufferId);
                }
                bufferId = 0;
            }
        }
    }

    private static final Map<AudioNodeRef, ActiveChannel> CHANNELS = new ConcurrentHashMap<>();
    private static final Map<UUID, DecodedPcm> READY_DECODES = new ConcurrentHashMap<>();

    private ClientAudioEngine() {
    }

    public static void onPlaybackState(PlaybackStatePayload payload) {
        ActiveChannel channel = CHANNELS.get(payload.jukeboxRef());
        if (channel == null) {
            channel = new ActiveChannel(payload);
            CHANNELS.put(payload.jukeboxRef(), channel);
        } else {
            channel.updateFrom(payload);
        }
        ensureTrackLoaded(channel);
    }

    public static void onStopPlayback(StopPlaybackPayload payload) {
        ActiveChannel removed = CHANNELS.remove(payload.jukeboxRef());
        if (removed != null) {
            removed.releaseOpenAL();
        }
    }

    public static void onTrackCached(UUID trackId) {
        for (ActiveChannel channel : CHANNELS.values()) {
            if (trackId.equals(channel.trackId) && !channel.ready && !channel.decoding) {
                ensureTrackLoaded(channel);
            }
        }
    }

    public static void stopAll() {
        for (ActiveChannel ch : CHANNELS.values()) {
            ch.releaseOpenAL();
        }
        CHANNELS.clear();
        for (DecodedPcm pcm : READY_DECODES.values()) {
            MemoryUtil.memFree(pcm.monoPcm);
        }
        READY_DECODES.clear();
    }

    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        if (ALC10.alcGetCurrentContext() == 0L) {
            return;
        }

        // Upload any freshly decoded mono PCM buffers on the main client thread
        if (!READY_DECODES.isEmpty()) {
            for (ActiveChannel ch : CHANNELS.values()) {
                if (!ch.ready && ch.trackId != null) {
                    DecodedPcm decoded = READY_DECODES.get(ch.trackId);
                    if (decoded != null) {
                        uploadToOpenAL(ch, decoded);
                    }
                }
            }
        }

        // Free any decoded buffers no longer referenced
        READY_DECODES.entrySet().removeIf(e -> {
            UUID id = e.getKey();
            boolean stillNeeded = CHANNELS.values().stream().anyMatch(ch -> id.equals(ch.trackId) && !ch.ready);
            if (!stillNeeded) {
                MemoryUtil.memFree(e.getValue().monoPcm);
                return true;
            }
            return false;
        });

        updateSpatialPositions(1.0f);

        long now = System.currentTimeMillis();
        for (ActiveChannel ch : CHANNELS.values()) {
            if (!ch.ready || ch.sourceId == 0) {
                continue;
            }
            float targetSec = Math.max(0.0f, (now - ch.localAnchorEpochMs) / 1000.0f);
            if (ch.durationSeconds > 0 && ch.loopSingle) {
                targetSec = targetSec % ch.durationSeconds;
            }
            if (!ch.started) {
                if (ch.durationSeconds > 0 && !ch.loopSingle && targetSec >= ch.durationSeconds) {
                    continue;
                }
                AL11.alSourcef(ch.sourceId, AL11.AL_SEC_OFFSET, targetSec);
                AL10.alSourcePlay(ch.sourceId);
                ch.started = true;
            } else {
                int state = AL10.alGetSourcei(ch.sourceId, AL10.AL_SOURCE_STATE);
                if (state == AL10.AL_PLAYING) {
                    float currentSec = AL11.alGetSourcef(ch.sourceId, AL11.AL_SEC_OFFSET);
                    if (Math.abs(currentSec - targetSec) > 0.35f && (ch.durationSeconds <= 0 || targetSec < ch.durationSeconds)) {
                        AL11.alSourcef(ch.sourceId, AL11.AL_SEC_OFFSET, targetSec);
                    }
                } else if (state == AL10.AL_STOPPED && ch.loopSingle) {
                    AL11.alSourcef(ch.sourceId, AL11.AL_SEC_OFFSET, targetSec);
                    AL10.alSourcePlay(ch.sourceId);
                }
            }
        }
    }

    public static void updateSpatialPositions(float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        Level level = mc.level;
        if (level == null || CHANNELS.isEmpty() || ALC10.alcGetCurrentContext() == 0L) {
            return;
        }
        Camera cam = mc.gameRenderer.getMainCamera();
        Vec3 camPos = cam.getPosition();
        Vector3f left = cam.getLeftVector();
        Vector3f up = cam.getUpVector();
        Vector3f look = cam.getLookVector();
        Vec3 camRight = new Vec3(-left.x, -left.y, -left.z);
        Vec3 camUp = new Vec3(up.x, up.y, up.z);
        Vec3 camForward = new Vec3(look.x, look.y, look.z);

        float maxDist = getMaxHearingDistance();
        float masterVol = mc.options.getSoundSourceVolume(SoundSource.MASTER);
        float recordsVol = mc.options.getSoundSourceVolume(SoundSource.RECORDS);
        long nowNanos = System.nanoTime();

        for (ActiveChannel ch : CHANNELS.values()) {
            if (!ch.ready || ch.sourceId == 0) {
                continue;
            }
            if (!ch.jukeboxRef.dimension().equals(level.dimension())) {
                ch.smoothGain = 0.0f;
                AL10.alSourcef(ch.sourceId, AL10.AL_GAIN, 0.0f);
                continue;
            }

            List<Vec3> emitterPositions = resolveAllEmitterPositions(level, ch, partialTick);
            SpatialAudioBlender.MixResult mix = SpatialAudioBlender.computeMix(
                    camPos, camRight, camUp, camForward, emitterPositions, maxDist
            );
            float targetGain = Math.max(0.0f, Math.min(1.0f, ch.volume * masterVol * recordsVol * mix.attenuation()));

            if (!ch.hasSmoothed) {
                ch.smoothX = mix.relX();
                ch.smoothY = mix.relY();
                ch.smoothZ = mix.relZ();
                ch.smoothGain = targetGain;
                ch.lastUpdateNanos = nowNanos;
                ch.hasSmoothed = true;
            } else {
                double dtSec = Math.max(0.0, Math.min(0.25, (nowNanos - ch.lastUpdateNanos) / 1_000_000_000.0));
                ch.lastUpdateNanos = nowNanos;
                float alpha = (float) (1.0 - Math.exp(-dtSec / SMOOTH_TIME_CONSTANT_SEC));

                ch.smoothX += (mix.relX() - ch.smoothX) * alpha;
                ch.smoothY += (mix.relY() - ch.smoothY) * alpha;
                ch.smoothZ += (mix.relZ() - ch.smoothZ) * alpha;
                ch.smoothGain += (targetGain - ch.smoothGain) * alpha;

                double len = Math.sqrt(ch.smoothX * ch.smoothX + ch.smoothY * ch.smoothY + ch.smoothZ * ch.smoothZ);
                if (len > 1e-6) {
                    ch.smoothX /= (float) len;
                    ch.smoothY /= (float) len;
                    ch.smoothZ /= (float) len;
                } else {
                    ch.smoothX = 0.0f;
                    ch.smoothY = 0.0f;
                    ch.smoothZ = -1.0f;
                }
            }

            AL10.alSource3f(ch.sourceId, AL10.AL_POSITION, ch.smoothX, ch.smoothY, ch.smoothZ);
            AL10.alSourcef(ch.sourceId, AL10.AL_GAIN, ch.smoothGain);
        }
    }

    private static float getMaxHearingDistance() {
        try {
            return ModConfigs.SERVER.maxHearingDistance.get();
        } catch (Throwable ignored) {
            return 64.0f;
        }
    }

    private static List<Vec3> resolveAllEmitterPositions(Level level, ActiveChannel ch, float partialTick) {
        List<AudioNodeRef> emitters = (ch.linkedSpeakers != null && !ch.linkedSpeakers.isEmpty())
                ? ch.linkedSpeakers
                : List.of(ch.jukeboxRef);

        List<Vec3> positions = new ArrayList<>(emitters.size());
        for (AudioNodeRef ref : emitters) {
            if (!ref.dimension().equals(level.dimension())) {
                continue;
            }
            Vec3 worldPos = resolveEmitterPosition(level, ref, partialTick);
            if (worldPos != null) {
                positions.add(worldPos);
            }
        }
        return positions;
    }

    private static Vec3 resolveEmitterPosition(Level level, AudioNodeRef ref, float partialTick) {
        if (ref.isOnContraption()) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player == null) {
                return null;
            }
            UUID entityUuid = ref.contraptionEntityUuid();
            for (Entity entity : level.getEntities(null,
                    mc.player.getBoundingBox().inflate(256.0))) {
                if (entity.getUUID().equals(entityUuid) && entity instanceof AbstractContraptionEntity ace) {
                    return ace.toGlobalVector(Vec3.atCenterOf(ref.localPos()), partialTick);
                }
            }
            return null;
        }
        return AeronauticsCompat.resolveClientWorldPos(level, ref.localPos());
    }

    private static void ensureTrackLoaded(ActiveChannel ch) {
        if (ch.trackId == null || ch.ready || ch.decoding) {
            return;
        }
        UUID trackId = ch.trackId;
        if (!ClientTrackCache.isCached(trackId)) {
            ClientTrackCache.requestIfMissing(trackId);
            return;
        }
        ch.decoding = true;
        Path path = ClientTrackCache.getCachedFile(trackId);
        DECODER.submit(() -> decodeOggAsync(trackId, path));
    }

    private static void decodeOggAsync(UUID trackId, Path oggPath) {
        ByteBuffer fileBuf = null;
        try (MemoryStack stack = MemoryStack.stackPush()) {
            byte[] bytes = Files.readAllBytes(oggPath);
            fileBuf = MemoryUtil.memAlloc(bytes.length);
            fileBuf.put(bytes).flip();

            IntBuffer channelsBuf = stack.mallocInt(1);
            IntBuffer sampleRateBuf = stack.mallocInt(1);
            ShortBuffer pcm = STBVorbis.stb_vorbis_decode_memory(fileBuf, channelsBuf, sampleRateBuf);
            if (pcm == null) {
                CreateMoreMusic.LOGGER.error("STBVorbis failed to decode track {}", trackId);
                return;
            }
            int channels = channelsBuf.get(0);
            int sampleRate = sampleRateBuf.get(0);

            long pcmAddr = MemoryUtil.memAddress0(pcm);
            ShortBuffer monoPcm;
            try {
                if (channels > 1) {
                    // Downmix multi-channel PCM to mono so OpenAL 3D spatialization always works
                    int frames = pcm.remaining() / channels;
                    monoPcm = MemoryUtil.memAllocShort(frames);
                    for (int f = 0; f < frames; f++) {
                        int sum = 0;
                        for (int c = 0; c < channels; c++) {
                            sum += pcm.get(f * channels + c);
                        }
                        monoPcm.put(f, (short) (sum / channels));
                    }
                    monoPcm.position(0).limit(frames);
                } else {
                    // Copy into JEMalloc buffer with matching ownership
                    int samples = pcm.remaining();
                    monoPcm = MemoryUtil.memAllocShort(samples);
                    monoPcm.put(pcm).flip();
                }
            } finally {
                // stb_vorbis_decode_memory allocates with C malloc, NOT jemalloc;
                // use base address (memAddress0) because monoPcm.put(pcm) advances position().
                LibCStdlib.nfree(pcmAddr);
            }

            DecodedPcm prev = READY_DECODES.put(trackId, new DecodedPcm(trackId, sampleRate, monoPcm));
            if (prev != null) {
                MemoryUtil.memFree(prev.monoPcm);
            }
        } catch (Throwable t) {
            CreateMoreMusic.LOGGER.error("Failed decoding cached track {}", trackId, t);
        } finally {
            if (fileBuf != null) {
                MemoryUtil.memFree(fileBuf);
            }
        }
    }

    private static void uploadToOpenAL(ActiveChannel ch, DecodedPcm decoded) {
        ch.releaseOpenAL();
        int buffer = AL10.alGenBuffers();
        AL10.alBufferData(buffer, AL10.AL_FORMAT_MONO16, decoded.monoPcm, decoded.sampleRate);

        int source = AL10.alGenSources();
        AL10.alSourcei(source, AL10.AL_BUFFER, buffer);
        // Listener-relative unit direction computed by SpatialAudioBlender for smooth multi-speaker L/R panning
        AL10.alSourcei(source, AL10.AL_SOURCE_RELATIVE, AL10.AL_TRUE);
        AL10.alSource3f(source, AL10.AL_POSITION, 0.0f, 0.0f, -1.0f);
        AL10.alSourcei(source, AL10.AL_LOOPING, ch.loopSingle ? AL10.AL_TRUE : AL10.AL_FALSE);
        AL10.alSourcef(source, AL10.AL_REFERENCE_DISTANCE, 1.0f);
        AL10.alSourcef(source, AL10.AL_ROLLOFF_FACTOR, 0.0f); // Custom perceptual attenuation via AL_GAIN

        ch.bufferId = buffer;
        ch.sourceId = source;
        ch.ready = true;
        ch.decoding = false;
        ch.started = false;
        ch.hasSmoothed = false;
    }
}
