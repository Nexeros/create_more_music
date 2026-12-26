package com.createmoremusic.audio;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

public final class OggValidator {

    private static final byte[] OGG_MAGIC = {'O', 'g', 'g', 'S'};

    private OggValidator() {
    }

    public static boolean hasOggMagic(byte[] data) {
        if (data == null || data.length < 4) {
            return false;
        }
        return data[0] == OGG_MAGIC[0]
                && data[1] == OGG_MAGIC[1]
                && data[2] == OGG_MAGIC[2]
                && data[3] == OGG_MAGIC[3];
    }

    public static boolean isOggFile(Path path) {
        if (path == null || !Files.isRegularFile(path)) {
            return false;
        }
        byte[] header = new byte[4];
        try (InputStream in = Files.newInputStream(path)) {
            int read = in.read(header);
            return read == 4 && hasOggMagic(header);
        } catch (IOException e) {
            return false;
        }
    }

    /**
     * Best-effort duration estimation by scanning the last Ogg page granule position.
     * Falls back to 0 when the stream header does not contain a Vorbis sample rate.
     */
    public static int estimateDurationSeconds(byte[] data) {
        if (!hasOggMagic(data) || data.length < 58) {
            return 0;
        }
        // Parse sample rate from the first Vorbis identification header packet ("vorbis" at offset 29)
        int sampleRate = 0;
        int limit = Math.min(data.length - 16, 256);
        for (int i = 0; i < limit; i++) {
            if (data[i] == 0x01
                    && data[i + 1] == 'v'
                    && data[i + 2] == 'o'
                    && data[i + 3] == 'r'
                    && data[i + 4] == 'b'
                    && data[i + 5] == 'i'
                    && data[i + 6] == 's') {
                // version (4 bytes) at i+7..i+10, channels (1 byte) at i+11, sample_rate (4 bytes LE) at i+12..i+15
                sampleRate = (data[i + 12] & 0xFF)
                        | ((data[i + 13] & 0xFF) << 8)
                        | ((data[i + 14] & 0xFF) << 16)
                        | ((data[i + 15] & 0xFF) << 24);
                break;
            }
        }
        if (sampleRate <= 0) {
            return 0;
        }
        // Scan backwards for the last OggS page header to read its 64-bit granule position
        int searchStart = Math.max(0, data.length - 65536);
        for (int i = data.length - 14; i >= searchStart; i--) {
            if (data[i] == 'O' && data[i + 1] == 'g' && data[i + 2] == 'g' && data[i + 3] == 'S') {
                long granule = 0L;
                for (int b = 0; b < 8; b++) {
                    granule |= ((long) (data[i + 6 + b] & 0xFF)) << (b * 8);
                }
                if (granule > 0L) {
                    return (int) Math.max(1L, Math.round((double) granule / sampleRate));
                }
            }
        }
        return 0;
    }
}
