package dev.ironsaddon.deep;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Pure maths of the dissolution cube cloud. Common and side-free: the client renderer and the game tests use it. */
public final class DissolveMath {
    private DissolveMath() {
    }

    /** A deterministic hash of {@code index} and {@code salt} in [0, 1). */
    public static float hash(int index, int salt) {
        int h = index * 0x9E3779B1 + salt * 0x85EBCA6B;
        h ^= h >>> 16;
        h *= 0x7FEB352D;
        h ^= h >>> 15;
        h *= 0x846CA68B;
        h ^= h >>> 16;
        return (h >>> 8) / (float) (1 << 24);
    }

    /** A slow, smooth wobble per cube: every component in [-amplitude, amplitude], the same for the same arguments. */
    public static Vec3 jitter(int cubeIndex, float time, float amplitude) {
        return new Vec3(wave(cubeIndex, 0, time) * amplitude, wave(cubeIndex, 1, time) * amplitude,
                wave(cubeIndex, 2, time) * amplitude);
    }

    /** A sine in [-1, 1] with a per-cube phase and a speed between 0.08 and 0.2 radians per tick. */
    private static float wave(int index, int axis, float time) {
        float speed = 0.08f + 0.12f * hash(index, axis * 2 + 1);
        float phase = hash(index, axis * 2 + 2) * Mth.TWO_PI;
        return (float) Math.sin(time * speed + phase);
    }

    /**
     * Keeps a point out of an entity's body. A point outside {@code box} grown by {@code margin} is unchanged; one inside
     * is moved along the axis of the nearest face of the grown box onto that face.
     */
    public static Vec3 deflect(Vec3 point, AABB box, double margin) {
        AABB grown = box.inflate(margin);
        if (!grown.contains(point)) {
            return point;
        }
        double toMinX = point.x - grown.minX, toMaxX = grown.maxX - point.x;
        double toMinY = point.y - grown.minY, toMaxY = grown.maxY - point.y;
        double toMinZ = point.z - grown.minZ, toMaxZ = grown.maxZ - point.z;
        double best = Math.min(Math.min(Math.min(toMinX, toMaxX), Math.min(toMinY, toMaxY)), Math.min(toMinZ, toMaxZ));
        if (best == toMaxX) {
            return new Vec3(grown.maxX, point.y, point.z);
        } else if (best == toMinX) {
            return new Vec3(grown.minX, point.y, point.z);
        } else if (best == toMaxZ) {
            return new Vec3(point.x, point.y, grown.maxZ);
        } else if (best == toMinZ) {
            return new Vec3(point.x, point.y, grown.minZ);
        } else if (best == toMaxY) {
            return new Vec3(point.x, grown.maxY, point.z);
        }
        return new Vec3(point.x, grown.minY, point.z);
    }

    /** How much a cube at {@code heightInBody} lags behind the body's motion: 1 at the feet, 0 at the head. */
    public static double trailLag(double heightInBody, double bodyHeight) {
        return bodyHeight <= 0 ? 0 : Mth.clamp(1 - heightInBody / bodyHeight, 0, 1);
    }

    /** Progress of a transition that started at game time {@code changedAt}: 0 at the start, 1 once it is over. */
    public static float transition(long changedAt, long now, float partialTick, int durationTicks) {
        if (durationTicks <= 0) {
            return 1;
        }
        return Mth.clamp((now - changedAt + partialTick) / durationTicks, 0, 1);
    }
}
