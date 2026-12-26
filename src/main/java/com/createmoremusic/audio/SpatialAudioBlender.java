package com.createmoremusic.audio;

import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Pure math spatial blender that combines any number of active speakers into a
 * single smooth listener-relative direction vector and perceptual attenuation.
 * Keeps strictly ONE OpenAL source per jukebox (zero phase/flanger artifacts)
 * while blending smoothly across left/right channels as the player moves.
 */
public final class SpatialAudioBlender {

    private static final double NEAR_FIELD_RADIUS = 1.5;

    public record MixResult(float relX, float relY, float relZ, float attenuation) {
    }

    private SpatialAudioBlender() {
    }

    public static float distanceAttenuation(double dist, float maxDist) {
        if (maxDist <= 0.0f || dist >= maxDist) {
            return 0.0f;
        }
        double clampedDist = Math.max(0.0, dist);
        float inv = 1.0f / (1.0f + (float) (clampedDist / 10.0));
        float ratio = (float) (clampedDist / maxDist);
        float taper = 1.0f - ratio * ratio;
        return Math.max(0.0f, inv * taper);
    }

    public static MixResult computeMix(
            Vec3 camPos,
            Vec3 camRight,
            Vec3 camUp,
            Vec3 camForward,
            List<Vec3> emitters,
            float maxDist
    ) {
        if (emitters == null || emitters.isEmpty() || maxDist <= 0.0f) {
            return new MixResult(0.0f, 0.0f, -1.0f, 0.0f);
        }

        double sumWeight = 0.0;
        double sumAttenSq = 0.0;
        double wx = 0.0;
        double wy = 0.0;
        double wz = 0.0;

        for (Vec3 p : emitters) {
            double dx = p.x - camPos.x;
            double dy = p.y - camPos.y;
            double dz = p.z - camPos.z;
            double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (dist >= maxDist) {
                continue;
            }
            float atten = distanceAttenuation(dist, maxDist);
            if (atten <= 0.0f) {
                continue;
            }
            double weight = (double) atten * (double) atten;
            double divisor = Math.max(dist, NEAR_FIELD_RADIUS);
            wx += (dx / divisor) * weight;
            wy += (dy / divisor) * weight;
            wz += (dz / divisor) * weight;
            sumWeight += weight;
            sumAttenSq += weight;
        }

        if (sumWeight <= 1e-6) {
            return new MixResult(0.0f, 0.0f, -1.0f, 0.0f);
        }

        float totalAtten = Math.min(1.0f, (float) Math.sqrt(sumAttenSq));
        double avgX = wx / sumWeight;
        double avgY = wy / sumWeight;
        double avgZ = wz / sumWeight;
        Vec3 avgDir = new Vec3(avgX, avgY, avgZ);
        double dirLen = Math.min(1.0, avgDir.length());

        double px = avgDir.dot(camRight);
        double py = avgDir.dot(camUp);
        // OpenAL listener forward is -Z
        double pzRaw = -avgDir.dot(camForward);

        // Smooth center fill when opposing speakers cancel out (dirLen -> 0)
        double zCenter = -Math.sqrt(Math.max(0.0, 1.0 - Math.min(1.0, px * px + py * py)));
        double pz = pzRaw * dirLen + zCenter * (1.0 - dirLen);

        double finalLen = Math.sqrt(px * px + py * py + pz * pz);
        if (finalLen <= 1e-6) {
            return new MixResult(0.0f, 0.0f, -1.0f, totalAtten);
        }
        return new MixResult(
                (float) (px / finalLen),
                (float) (py / finalLen),
                (float) (pz / finalLen),
                totalAtten
        );
    }
}
