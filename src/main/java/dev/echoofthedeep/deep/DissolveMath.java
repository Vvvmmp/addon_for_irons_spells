package dev.echoofthedeep.deep;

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
        return new Vec3(jitter(cubeIndex, 0, time, amplitude), jitter(cubeIndex, 1, time, amplitude),
                jitter(cubeIndex, 2, time, amplitude));
    }

    /** One component ({@code axis} 0, 1, 2 for x, y, z) of {@link #jitter(int, float, float)}, without allocating. */
    public static float jitter(int cubeIndex, int axis, float time, float amplitude) {
        return wave(cubeIndex, axis, time) * amplitude;
    }

    /** A sine in [-1, 1] with a per-cube phase and a speed between 0.08 and 0.2 radians per tick. */
    private static float wave(int index, int axis, float time) {
        float speed = 0.08f + 0.12f * hash(index, axis * 2 + 1);
        float phase = hash(index, axis * 2 + 2) * Mth.TWO_PI;
        return (float) Math.sin(time * speed + phase);
    }

    /**
     * Makes the cloud part around an entity's body: inside the box's height range, a point within {@code radius + soft}
     * of the box's vertical axis is pushed out horizontally, to {@code radius} at the axis and smoothly less further out,
     * so cubes wrap around both sides of the body instead of snapping onto one face. {@code radius} is the half width of
     * the box scaled to enclose its corners, plus {@code margin}. Points above, below or outside are unchanged.
     * {@code angle} picks the direction for a point exactly on the axis.
     */
    public static Vec3 flowAround(Vec3 point, AABB box, double margin, double soft, double angle) {
        double[] xz = {point.x, point.z};
        return flowAround(xz, point.y, box, margin, soft, angle) ? new Vec3(xz[0], point.y, xz[1]) : point;
    }

    /**
     * {@link #flowAround(Vec3, AABB, double, double, double)} in place, without allocating: {@code xz} holds the point's x
     * and z and is moved; {@code y} never changes. Returns whether the point moved.
     */
    public static boolean flowAround(double[] xz, double y, AABB box, double margin, double soft, double angle) {
        if (y < box.minY - margin || y > box.maxY + margin) {
            return false;
        }
        double radius = 0.5 * Math.max(box.getXsize(), box.getZsize()) * Math.sqrt(2) + margin;
        double outer = radius + soft;
        double cx = (box.minX + box.maxX) / 2, cz = (box.minZ + box.maxZ) / 2;
        double dx = xz[0] - cx, dz = xz[1] - cz;
        double d = Math.sqrt(dx * dx + dz * dz);
        if (d >= outer) {
            return false;
        }
        double target = radius + soft * (d / outer);
        if (d < 1e-6) {
            dx = Math.cos(angle);
            dz = Math.sin(angle);
            d = 1;
        }
        xz[0] = cx + dx / d * target;
        xz[1] = cz + dz / d * target;
        return true;
    }

    /** How much a cube at {@code heightInBody} lags behind the body's motion: 1 at the feet, 0 at the head. */
    public static double trailLag(double heightInBody, double bodyHeight) {
        return bodyHeight <= 0 ? 0 : Mth.clamp(1 - heightInBody / bodyHeight, 0, 1);
    }

    /**
     * Whether quads of the render type named {@code name} are part of the body: entity, armour and item layers, also as
     * NeoForge draws them (a block item whose model asks for cutout comes as {@code neoforge_item_entity_cutout}), but
     * no glint and no shadow.
     */
    public static boolean isBodyLayer(String name) {
        String base = name.startsWith("neoforge_") ? name.substring("neoforge_".length()) : name;
        return (base.startsWith("entity_") || base.startsWith("armor_") || base.startsWith("item_"))
                && !base.contains("glint") && !base.equals("entity_shadow");
    }

    /**
     * Whether a quad lies over a cube of another quad, as a hat over a head: the faces are parallel (either way round)
     * and the cube is within the quad's extent, {@code margin} included. The quad's unit axes (u, v, normal) are the
     * nine floats from {@code axes[a]}, its first corner the three from {@code corners[p]}, its edges {@code edgeS} along
     * u and {@code edgeT} along v; the cube's quad axes start at {@code axes[b]}. Thin faces side by side, such as the
     * pixel edges along a stick, do not cover each other.
     */
    public static boolean covers(float[] axes, int a, float[] corners, int p, float edgeS, float edgeT, int b,
                                 float x, float y, float z, float margin) {
        float dot = axes[a + 6] * axes[b + 6] + axes[a + 7] * axes[b + 7] + axes[a + 8] * axes[b + 8];
        if (Math.abs(dot) < 0.9f) {
            return false;
        }
        float dx = x - corners[p], dy = y - corners[p + 1], dz = z - corners[p + 2];
        float s = dx * axes[a] + dy * axes[a + 1] + dz * axes[a + 2];
        float t = dx * axes[a + 3] + dy * axes[a + 4] + dz * axes[a + 5];
        return s >= -margin && s <= edgeS + margin && t >= -margin && t <= edgeT + margin;
    }

    /**
     * The factor that brings a trail offset of length {@code distance} within {@code reach}: about 1 for short offsets,
     * a soft cap (tanh) for long ones, so a fast body keeps a compact cloud instead of a stretched streak.
     */
    public static double trailScale(double distance, double reach) {
        return distance < 1e-9 ? 1 : reach * Math.tanh(distance / reach) / distance;
    }

    /** Progress of a transition that started at game time {@code changedAt}: 0 at the start, 1 once it is over. */
    public static float transition(long changedAt, long now, float partialTick, int durationTicks) {
        if (durationTicks <= 0) {
            return 1;
        }
        return Mth.clamp((now - changedAt + partialTick) / durationTicks, 0, 1);
    }
}
