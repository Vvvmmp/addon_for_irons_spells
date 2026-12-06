package dev.ironsaddon.siphon;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/** Umbral Siphon's light reading, mana formula and the scorched-light lock. */
public final class SiphonMath {
    /** The C of ManaGain: the cast's mana cost (builder's call). */
    public static final double C = 100;
    public static final double DAY_FACTOR = 1.0;
    public static final double NIGHT_FACTOR = 0.25;
    public static final int GRID_STEP = 2;
    public static final int SOURCE_EMISSION = 8;
    public static final int SOURCE_MANA = 8;
    public static final int SOURCE_MANA_CAP = 120;
    /** The scorched-light lock: 20 s. */
    public static final int SCORCH_TICKS = 400;

    /** Per level, in memory only: a new level object (world reload) starts clean. */
    private static final Map<Level, List<Scorch>> SCORCHED = new WeakHashMap<>();

    private SiphonMath() {
    }

    public record Sample(double avgLight, int sources) {
    }

    private record Scorch(Vec3 centre, double radius, long expiresAt) {
    }

    /** {@code max(block, sky x kDay)}: kDay 1.0 by day, 0.25 at night or in thunder; no sky without skylight. */
    public static double effectiveLight(Level level, BlockPos pos) {
        int block = level.getBrightness(LightLayer.BLOCK, pos);
        int sky = level.dimensionType().hasSkyLight() ? level.getBrightness(LightLayer.SKY, pos) : 0;
        double kDay = level.isDay() && !level.isThundering() ? DAY_FACTOR : NIGHT_FACTOR;
        return Math.max(block, sky * kDay);
    }

    /** Average light over air blocks on a 2-block grid in the sphere, and the light sources in the sphere. */
    public static Sample sample(ServerLevel level, Vec3 c, double r) {
        int reach = (int) Math.ceil(r);
        double total = 0;
        int points = 0;
        for (int dx = -reach; dx <= reach; dx += GRID_STEP) {
            for (int dy = -reach; dy <= reach; dy += GRID_STEP) {
                for (int dz = -reach; dz <= reach; dz += GRID_STEP) {
                    if (dx * dx + dy * dy + dz * dz > r * r) {
                        continue;
                    }
                    BlockPos pos = BlockPos.containing(c.x + dx, c.y + dy, c.z + dz);
                    if (level.isLoaded(pos) && level.getBlockState(pos).isAir()) {
                        total += effectiveLight(level, pos);
                        points++;
                    }
                }
            }
        }
        int sources = 0;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        BlockPos centre = BlockPos.containing(c);
        for (int dx = -reach; dx <= reach; dx++) {
            for (int dy = -reach; dy <= reach; dy++) {
                for (int dz = -reach; dz <= reach; dz++) {
                    pos.set(centre.getX() + dx, centre.getY() + dy, centre.getZ() + dz);
                    if (Vec3.atCenterOf(pos).distanceToSqr(c) <= r * r && level.isLoaded(pos)
                            && level.getBlockState(pos).getLightEmission(level, pos) >= SOURCE_EMISSION) {
                        sources++;
                    }
                }
            }
        }
        return new Sample(points == 0 ? 0 : total / points, sources);
    }

    /** {@code C x (0.2 + 1.3 x avg / 15) + min(sources x 8, 120)}. */
    public static double manaGain(double avgLight, int sources) {
        return C * (0.2 + 1.3 * avgLight / 15) + Math.min(sources * SOURCE_MANA, SOURCE_MANA_CAP);
    }

    /** Whether {@code centre} lies within the radius of a live scorched-light lock. */
    public static boolean scorched(ServerLevel level, Vec3 centre) {
        List<Scorch> list = SCORCHED.get(level);
        if (list == null) {
            return false;
        }
        long now = level.getGameTime();
        list.removeIf(s -> s.expiresAt() <= now);
        return list.stream().anyMatch(s -> s.centre().distanceToSqr(centre) <= s.radius() * s.radius());
    }

    /** Locks the light within {@code r} of {@code centre} for 20 s. */
    public static void markScorched(ServerLevel level, Vec3 centre, double r) {
        SCORCHED.computeIfAbsent(level, l -> new ArrayList<>()).add(new Scorch(centre, r, level.getGameTime() + SCORCH_TICKS));
    }
}
