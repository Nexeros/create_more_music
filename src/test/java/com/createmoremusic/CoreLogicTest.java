package com.createmoremusic;

import com.createmoremusic.audio.AudioChannelKey;
import com.createmoremusic.audio.AudioNodeRef;
import com.createmoremusic.audio.OggValidator;
import com.createmoremusic.audio.SpatialAudioBlender;
import com.createmoremusic.client.ClientAudioUploader;
import com.createmoremusic.component.TrackInfo;
import com.mojang.serialization.JsonOps;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class CoreLogicTest {

    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void trackInfoCodecAndStreamCodecRoundTrip() {
        UUID id = UUID.randomUUID();
        TrackInfo original = new TrackInfo(id, "Brass Waltz", "brass_waltz.ogg", 125);

        var json = TrackInfo.CODEC.encodeStart(JsonOps.INSTANCE, original).getOrThrow();
        TrackInfo decodedJson = TrackInfo.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        assertEquals(original, decodedJson);
        assertEquals("2:05", original.formattedDuration());

        ByteBuf buf = Unpooled.buffer();
        TrackInfo.STREAM_CODEC.encode(buf, original);
        TrackInfo decodedBuf = TrackInfo.STREAM_CODEC.decode(buf);
        assertEquals(original, decodedBuf);
    }

    @Test
    void audioNodeRefRoundTripStaticAndContraption() {
        ResourceKey<Level> overworld = ResourceKey.create(Registries.DIMENSION, ResourceLocation.withDefaultNamespace("overworld"));

        AudioNodeRef staticRef = AudioNodeRef.ofStatic(overworld, new BlockPos(10, 64, -20));
        assertFalse(staticRef.isOnContraption());
        CompoundTag staticTag = staticRef.save();
        assertEquals(staticRef, AudioNodeRef.load(staticTag));

        ByteBuf buf1 = Unpooled.buffer();
        AudioNodeRef.STREAM_CODEC.encode(buf1, staticRef);
        assertEquals(staticRef, AudioNodeRef.STREAM_CODEC.decode(buf1));

        UUID contraptionId = UUID.randomUUID();
        AudioNodeRef movingRef = AudioNodeRef.ofContraption(overworld, contraptionId, new BlockPos(1, 2, 3));
        assertTrue(movingRef.isOnContraption());
        CompoundTag movingTag = movingRef.save();
        assertEquals(movingRef, AudioNodeRef.load(movingTag));

        ByteBuf buf2 = Unpooled.buffer();
        AudioNodeRef.STREAM_CODEC.encode(buf2, movingRef);
        assertEquals(movingRef, AudioNodeRef.STREAM_CODEC.decode(buf2));
    }

    @Test
    void audioChannelKeyDistinguishesCustomNames() {
        ItemStack plainA = new ItemStack(Items.STONE);
        ItemStack plainB = new ItemStack(Items.STONE);
        ItemStack namedAlpha = new ItemStack(Items.STONE);
        namedAlpha.set(DataComponents.CUSTOM_NAME, Component.literal("Alpha"));
        ItemStack namedAlpha2 = new ItemStack(Items.STONE);
        namedAlpha2.set(DataComponents.CUSTOM_NAME, Component.literal("Alpha"));
        ItemStack namedBeta = new ItemStack(Items.STONE);
        namedBeta.set(DataComponents.CUSTOM_NAME, Component.literal("Beta"));

        AudioChannelKey emptyKey = AudioChannelKey.of(ItemStack.EMPTY, ItemStack.EMPTY);
        assertEquals(AudioChannelKey.EMPTY, emptyKey);
        assertTrue(emptyKey.isEmpty());

        assertEquals(
                AudioChannelKey.of(plainA, ItemStack.EMPTY),
                AudioChannelKey.of(plainB, ItemStack.EMPTY)
        );
        assertEquals(
                AudioChannelKey.of(namedAlpha, ItemStack.EMPTY),
                AudioChannelKey.of(namedAlpha2, ItemStack.EMPTY)
        );
        assertEquals(
                AudioChannelKey.of(namedAlpha, ItemStack.EMPTY).hashCode(),
                AudioChannelKey.of(namedAlpha2, ItemStack.EMPTY).hashCode()
        );
        assertNotEquals(
                AudioChannelKey.of(plainA, ItemStack.EMPTY),
                AudioChannelKey.of(namedAlpha, ItemStack.EMPTY)
        );
        assertNotEquals(
                AudioChannelKey.of(namedAlpha, ItemStack.EMPTY),
                AudioChannelKey.of(namedBeta, ItemStack.EMPTY)
        );
    }

    @Test
    void ffmpegConversionProducesValidOgg(@TempDir Path tempDir) throws Exception {
        Path resolved = ClientAudioUploader.resolveFfmpegExecutable();
        Assumptions.assumeTrue(resolved != null, "Skipping ffmpeg test: ffmpeg is not installed in this environment");
        assertTrue(Files.isRegularFile(resolved));

        Path wav = tempDir.resolve("sine.wav");
        Path ogg = tempDir.resolve("sine.ogg");

        Process gen = new ProcessBuilder(
                resolved.toAbsolutePath().toString(), "-y", "-f", "lavfi", "-i", "sine=frequency=440:duration=0.3",
                wav.toAbsolutePath().toString()
        ).redirectErrorStream(true).start();
        gen.getInputStream().readAllBytes();
        assertEquals(0, gen.waitFor(), "Failed to synthesize test WAV via ffmpeg");

        ClientAudioUploader.ConversionResult result = ClientAudioUploader.convertWithFfmpegDetailed(wav, ogg);
        assertTrue(result.success(), "convertWithFfmpegDetailed failed: " + result.message());
        assertTrue(Files.isRegularFile(ogg));
        assertTrue(OggValidator.isOggFile(ogg));
        byte[] bytes = Files.readAllBytes(ogg);
        assertTrue(OggValidator.hasOggMagic(bytes));
        assertTrue(OggValidator.estimateDurationSeconds(bytes) >= 1);

        // Verify files containing both audio and an attached video/album-art stream still convert cleanly (-vn -map 0:a:0)
        Path cover = tempDir.resolve("cover.png");
        Path mp3WithArt = tempDir.resolve("with_art.mp3");
        Path oggFromArt = tempDir.resolve("with_art.ogg");

        Process genImg = new ProcessBuilder(
                resolved.toAbsolutePath().toString(), "-y", "-f", "lavfi", "-i", "color=c=blue:s=32x32:d=0.1",
                "-frames:v", "1", cover.toAbsolutePath().toString()
        ).redirectErrorStream(true).start();
        genImg.getInputStream().readAllBytes();
        assertEquals(0, genImg.waitFor(), "Failed to synthesize test cover PNG");

        Process genMp3 = new ProcessBuilder(
                resolved.toAbsolutePath().toString(), "-y",
                "-i", wav.toAbsolutePath().toString(),
                "-i", cover.toAbsolutePath().toString(),
                "-map", "0:a", "-map", "1:v",
                "-c:v", "mjpeg", "-disposition:v:0", "attached_pic",
                mp3WithArt.toAbsolutePath().toString()
        ).redirectErrorStream(true).start();
        genMp3.getInputStream().readAllBytes();
        if (genMp3.waitFor() == 0) {
            ClientAudioUploader.ConversionResult artResult =
                    ClientAudioUploader.convertWithFfmpegDetailed(mp3WithArt, oggFromArt);
            assertTrue(artResult.success(), "Conversion of MP3 with album art failed: " + artResult.message());
            assertTrue(OggValidator.isOggFile(oggFromArt));
        }
    }

    @Test
    void spatialAudioBlenderPansSmoothlyAcrossOpposingSpeakers() {
        Vec3 camRight = new Vec3(1, 0, 0);
        Vec3 camUp = new Vec3(0, 1, 0);
        Vec3 camForward = new Vec3(0, 0, -1);
        float maxDist = 64.0f;

        // Single left speaker pans hard left
        SpatialAudioBlender.MixResult leftOnly = SpatialAudioBlender.computeMix(
                Vec3.ZERO, camRight, camUp, camForward, List.of(new Vec3(-6, 0, 0)), maxDist
        );
        assertTrue(leftOnly.relX() < -0.9f, "Expected left pan, got " + leftOnly.relX());
        assertTrue(leftOnly.attenuation() > 0.0f);

        // Opposite speakers at equal distance blend cleanly to center (not snapped L or R!)
        List<Vec3> pair = List.of(new Vec3(-6, 0, 0), new Vec3(6, 0, 0));
        SpatialAudioBlender.MixResult center = SpatialAudioBlender.computeMix(
                Vec3.ZERO, camRight, camUp, camForward, pair, maxDist
        );
        assertTrue(Math.abs(center.relX()) < 1e-4f, "Expected centered relX, got " + center.relX());
        assertTrue(center.relZ() < -0.99f, "Expected forward center fill relZ, got " + center.relZ());
        assertTrue(center.attenuation() > 0.0f);

        // Sweeping player from x=-5.5 to x=+5.5 between speakers at -6 and +6 stays smooth everywhere,
        // and moves monotonically left->right (- -> 0 -> +) outside the near-field softening radius [-4.5, +4.5]
        float prevRelX = Float.NEGATIVE_INFINITY;
        for (int i = -55; i <= 55; i++) {
            double x = i * 0.1;
            SpatialAudioBlender.MixResult m = SpatialAudioBlender.computeMix(
                    new Vec3(x, 0, 0), camRight, camUp, camForward, pair, maxDist
            );
            if (prevRelX > Float.NEGATIVE_INFINITY) {
                assertTrue(Math.abs(m.relX() - prevRelX) < 0.1f,
                        "Detected panning snap at x=" + x + ": delta=" + Math.abs(m.relX() - prevRelX));
            }
            if (i >= -44 && i <= 45) {
                assertTrue(m.relX() >= prevRelX - 1e-5f,
                        "Expected monotonic left->right transition at x=" + x + ": prev=" + prevRelX + " curr=" + m.relX());
            }
            if (i == -45) {
                assertTrue(m.relX() < -0.7f, "Expected clearly left pan at x=-4.5, got " + m.relX());
            }
            if (i == 45) {
                assertTrue(m.relX() > 0.7f, "Expected clearly right pan at x=+4.5, got " + m.relX());
            }
            prevRelX = m.relX();
        }

        // Out-of-range speaker returns zero attenuation
        SpatialAudioBlender.MixResult far = SpatialAudioBlender.computeMix(
                Vec3.ZERO, camRight, camUp, camForward, List.of(new Vec3(100, 0, 0)), maxDist
        );
        assertEquals(0.0f, far.attenuation(), 1e-6f);
    }
}
