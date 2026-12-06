package dev.ironsaddon.client.dissolve;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.ironsaddon.IronsAddon;
import dev.ironsaddon.client.ClientState;
import dev.ironsaddon.deep.DissolveMath;
import dev.ironsaddon.deep.DissolvedState;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Draws a dissolved player as a cloud of small cubes in the real colours of what would be drawn: the body is rendered
 * into a {@link QuadCapture} instead of the screen, each captured quad is cut into cells of about 2x2 skin pixels, and
 * each cell becomes a cube coloured by the texture pixel at its centre. Per frame each cube jitters, lags behind the
 * body's motion, scatters during the crumble/reveal transitions and is pushed out of nearby entities' hitboxes.
 * Everything is recomputed per frame from the captured quads (no per-frame texture reads) into reused arrays.
 */
public final class DissolveRenderer {
    // Tuning, all in one place. Lengths in blocks, times in ticks.
    /** Cube edge: two skin pixels. */
    static final float CUBE_SIZE = 2 / 16f;
    /** Fraction of a cell a cube fills: the small gap shows the body is made of separate cubes. */
    static final float CUBE_FILL = 0.85f;
    static final float JITTER = 0.03f;
    /** How many ticks of motion the feet lag behind. */
    static final float TRAIL_TICKS = 3;
    /** Peak outward distance of the crumble and reveal scatter. */
    static final float SCATTER = 0.6f;
    static final double DEFLECT_RADIUS = 4;
    static final double DEFLECT_MARGIN = 0.05;
    /** Crumbling into cubes; the cubes fly out and settle into the body's shape. */
    public static final int DISSOLVE_TICKS = 10;
    /** Revealing; the cubes burst out and fly together into the body, then the normal body is drawn. */
    public static final int REVEAL_TICKS = 6;
    /** Faster per-tick motion is a teleport, not a trail. */
    private static final double MAX_TRAIL_SPEED = 2;
    /** Quads with an edge shorter than this are degenerate (flat GeckoLib cubes). */
    private static final float MIN_EDGE = 0.005f;
    private static final int MAX_CELLS_PER_EDGE = 16;
    private static final int MAX_CUBES = 6000;
    /** Neutral grey when a texture can not be read. */
    private static final int FALLBACK_COLOUR = 0xFF8A8A8A;
    private static final ResourceLocation CUBE_TEXTURE = IronsAddon.id("textures/misc/dissolve_cube.png");

    /** Where the body is drawn: the world gets trail and deflection; the GUI preview and the first-person arm do not. */
    private enum Mode { WORLD, GUI, HAND }

    private static final QuadCapture CAPTURE = new QuadCapture();
    private static boolean capturing;

    // Cubes of the current frame, in the space before the caller's pose (block units).
    private static int cubeCount;
    private static float[] cubes = new float[4 * 1024]; // x, y, z, half size
    private static int[] cubeColours = new int[1024];

    private static final Matrix4f INVERSE = new Matrix4f();
    private static final Vector3f SCRATCH = new Vector3f();
    private static final Vector3f[] AXES = {new Vector3f(), new Vector3f(), new Vector3f()};
    private static final Vector3f[] NORMALS = new Vector3f[6];
    private static final float[] CORNER = new float[3];
    private static final float[] CENTRE = new float[3];
    private static final float[] CAMERA = new float[3];
    private static final List<AABB> OBSTACLES = new ArrayList<>();

    static {
        for (int i = 0; i < 6; i++) {
            NORMALS[i] = new Vector3f();
        }
    }

    private DissolveRenderer() {
    }

    /** True while the body is being re-rendered into the capture: the render event handlers must let it through. */
    public static boolean isCapturing() {
        return capturing;
    }

    /**
     * The capture while {@link #isCapturing()}, else null. For renderers that ignore the buffer source they are given:
     * GeckoLib armour draws into Minecraft's global buffer source and must be pointed at this one instead.
     */
    public static MultiBufferSource captureBuffers() {
        return capturing ? CAPTURE : null;
    }

    /** Whether a buffer handed out by the capture keeps body quads; glint and trim buffers do not. */
    public static boolean isBodyBuffer(VertexConsumer buffer) {
        return QuadCapture.recordsBody(buffer);
    }

    /**
     * How scattered the cubes are, in [0, 1], or -1 when the player is drawn normally (not dissolved and not
     * revealing).
     */
    public static float scatter(Player player, float partialTick) {
        boolean dissolved = DissolvedState.isDissolved(player);
        long changedAt = ClientState.dissolvedChangedAt(player.getId());
        if (changedAt == Long.MIN_VALUE) {
            return dissolved ? 0 : -1;
        }
        long now = player.level().getGameTime();
        if (dissolved) {
            return pulse(DissolveMath.transition(changedAt, now, partialTick, DISSOLVE_TICKS), 0.3f);
        }
        float t = DissolveMath.transition(changedAt, now, partialTick, REVEAL_TICKS);
        return t >= 1 ? -1 : pulse(t, 0.25f);
    }

    /** 0 at t = 0, rising smoothly to 1 at {@code peak}, falling smoothly back to 0 at t = 1. */
    private static float pulse(float t, float peak) {
        float x = t < peak ? t / peak : 1 - (t - peak) / (1 - peak);
        return x * x * (3 - 2 * x);
    }

    /** The whole body, in the world or in a GUI preview (the inventory), instead of the normal body. */
    public static void renderBody(AbstractClientPlayer player, PlayerRenderer renderer, PoseStack poseStack,
                                  MultiBufferSource buffers, int packedLight, float partialTick, float scatter) {
        Matrix4f pose = poseStack.last().pose();
        // In the world the entity pose is a plain translation; a GUI preview scales it (by about 30).
        Mode mode = Math.abs(pose.determinant() - 1) > 0.01f ? Mode.GUI : Mode.WORLD;
        capture(pose, () -> renderer.render(player, player.getYRot(), partialTick, poseStack, CAPTURE, packedLight));
        draw(player, renderer, poseStack, buffers, packedLight, partialTick, scatter, mode);
    }

    /** The first-person arm. */
    public static void renderArm(AbstractClientPlayer player, PlayerRenderer renderer, HumanoidArm arm, PoseStack poseStack,
                                 MultiBufferSource buffers, int packedLight, float partialTick, float scatter) {
        capture(poseStack.last().pose(), () -> {
            if (arm == HumanoidArm.RIGHT) {
                renderer.renderRightHand(poseStack, CAPTURE, packedLight, player);
            } else {
                renderer.renderLeftHand(poseStack, CAPTURE, packedLight, player);
            }
        });
        draw(player, renderer, poseStack, buffers, packedLight, partialTick, scatter, Mode.HAND);
    }

    private static void capture(Matrix4f pose, Runnable render) {
        INVERSE.set(pose).invert();
        CAPTURE.begin(INVERSE);
        capturing = true;
        try {
            render.run();
        } finally {
            capturing = false;
            CAPTURE.finish();
        }
        voxelize();
    }

    /** Cuts every captured quad into cells of about {@link #CUBE_SIZE} and keeps the opaque ones as cubes. */
    private static void voxelize() {
        cubeCount = 0;
        QuadCapture q = CAPTURE;
        ResourceLocation lastTexture = null;
        TexturePixels.Pixels pixels = null;
        for (int quad = 0; quad < q.quadCount && cubeCount < MAX_CUBES; quad++) {
            if (q.textures[quad] != lastTexture) {
                lastTexture = q.textures[quad];
                pixels = TexturePixels.get(lastTexture);
            }
            int p = quad * 12;
            int t = quad * 8;
            float[] pos = q.positions;
            float[] uv = q.uvs;
            float edgeS = distance(pos, p, p + 3);
            float edgeT = distance(pos, p + 3, p + 6);
            if (edgeS < MIN_EDGE || edgeT < MIN_EDGE) {
                continue;
            }
            int cellsS = Mth.clamp(Math.round(edgeS / CUBE_SIZE), 1, MAX_CELLS_PER_EDGE);
            int cellsT = Mth.clamp(Math.round(edgeT / CUBE_SIZE), 1, MAX_CELLS_PER_EDGE);
            float half = 0.5f * CUBE_FILL * Math.min(edgeS / cellsS, edgeT / cellsT);
            int tint = q.colours[quad];
            for (int j = 0; j < cellsT; j++) {
                float ct = (j + 0.5f) / cellsT;
                for (int i = 0; i < cellsS; i++) {
                    float cs = (i + 0.5f) / cellsS;
                    int colour;
                    if (pixels != null) {
                        float u = bilerp(uv, t, 2, cs, ct);
                        float v = bilerp(uv, t + 1, 2, cs, ct);
                        int px = Mth.clamp((int) (u * pixels.width()), 0, pixels.width() - 1);
                        int py = Mth.clamp((int) (v * pixels.height()), 0, pixels.height() - 1);
                        int abgr = pixels.abgr()[py * pixels.width() + px];
                        if (abgr >>> 24 < 128) {
                            continue;
                        }
                        colour = 0xFF000000 | (abgr & 0xFF) << 16 | (abgr >> 8 & 0xFF) << 8 | abgr >> 16 & 0xFF;
                    } else {
                        colour = FALLBACK_COLOUR;
                    }
                    if (tint >>> 24 < 128) {
                        continue; // a (nearly) see-through layer
                    }
                    addCube(bilerp(pos, p, 3, cs, ct), bilerp(pos, p + 1, 3, cs, ct), bilerp(pos, p + 2, 3, cs, ct),
                            half, multiply(colour, tint));
                    if (cubeCount >= MAX_CUBES) {
                        return;
                    }
                }
            }
        }
    }

    private static void addCube(float x, float y, float z, float half, int colour) {
        if (cubeCount == cubeColours.length) {
            cubes = Arrays.copyOf(cubes, cubeCount * 8);
            cubeColours = Arrays.copyOf(cubeColours, cubeCount * 2);
        }
        int c = cubeCount * 4;
        cubes[c] = x;
        cubes[c + 1] = y;
        cubes[c + 2] = z;
        cubes[c + 3] = half;
        cubeColours[cubeCount++] = colour;
    }

    /**
     * Bilinear value at (s, t) of four corners stored {@code stride} apart from {@code offset}: corner 0 at (0, 0),
     * 1 at (1, 0), 2 at (1, 1), 3 at (0, 1).
     */
    private static float bilerp(float[] values, int offset, int stride, float s, float t) {
        float a = Mth.lerp(s, values[offset], values[offset + stride]);
        float b = Mth.lerp(s, values[offset + 3 * stride], values[offset + 2 * stride]);
        return Mth.lerp(t, a, b);
    }

    private static float distance(float[] pos, int a, int b) {
        float dx = pos[a] - pos[b], dy = pos[a + 1] - pos[b + 1], dz = pos[a + 2] - pos[b + 2];
        return Mth.sqrt(dx * dx + dy * dy + dz * dz);
    }

    private static int multiply(int colour, int tint) {
        int r = (colour >> 16 & 0xFF) * (tint >> 16 & 0xFF) / 255;
        int g = (colour >> 8 & 0xFF) * (tint >> 8 & 0xFF) / 255;
        int b = (colour & 0xFF) * (tint & 0xFF) / 255;
        return 0xFF000000 | r << 16 | g << 8 | b;
    }

    private static void draw(AbstractClientPlayer player, PlayerRenderer renderer, PoseStack poseStack, MultiBufferSource buffers,
                             int packedLight, float partialTick, float scatter, Mode mode) {
        if (cubeCount == 0) {
            return;
        }
        float time = player.tickCount + partialTick;
        double height = player.getBbHeight();

        // World only: the body's motion this tick (for the trail) and the nearby hitboxes (to flow around).
        double vx = 0, vy = 0, vz = 0;
        OBSTACLES.clear();
        if (mode == Mode.WORLD) {
            vx = player.getX() - player.xo;
            vy = player.getY() - player.yo;
            vz = player.getZ() - player.zo;
            if (vx * vx + vy * vy + vz * vz > MAX_TRAIL_SPEED * MAX_TRAIL_SPEED) {
                vx = vy = vz = 0;
            }
            collectObstacles(player, renderer, partialTick);
        }

        Matrix4f pose = poseStack.last().pose();
        PoseStack.Pose last = poseStack.last();
        pose.transformDirection(1, 0, 0, AXES[0]);
        pose.transformDirection(0, 1, 0, AXES[1]);
        pose.transformDirection(0, 0, 1, AXES[2]);
        for (int axis = 0; axis < 3; axis++) {
            last.transformNormal(axis == 0 ? 1 : 0, axis == 1 ? 1 : 0, axis == 2 ? 1 : 0, NORMALS[axis * 2]);
            last.transformNormal(axis == 0 ? -1 : 0, axis == 1 ? -1 : 0, axis == 2 ? -1 : 0, NORMALS[axis * 2 + 1]);
        }
        // The camera, in cube space, to draw only the faces turned towards it. A GUI preview is orthographic: all faces.
        INVERSE.set(pose).invert().transformPosition(0, 0, 0, SCRATCH);
        CAMERA[0] = SCRATCH.x;
        CAMERA[1] = SCRATCH.y;
        CAMERA[2] = SCRATCH.z;
        boolean allFaces = mode == Mode.GUI;

        VertexConsumer out = buffers.getBuffer(RenderType.entityCutoutNoCull(CUBE_TEXTURE));
        int overlay = LivingEntityRenderer.getOverlayCoords(player, 0);
        for (int i = 0; i < cubeCount; i++) {
            int c = i * 4;
            double x = cubes[c], y = cubes[c + 1], z = cubes[c + 2];
            float half = cubes[c + 3];
            Vec3 jitter = DissolveMath.jitter(i, time, JITTER);
            x += jitter.x;
            y += jitter.y;
            z += jitter.z;
            if (mode == Mode.WORLD) {
                // The feet lag most; each cube a little differently, so the trail streams instead of shearing.
                double lag = -DissolveMath.trailLag(y, height) * TRAIL_TICKS * (0.5 + DissolveMath.hash(i, 7));
                x += vx * lag;
                y += vy * lag;
                z += vz * lag;
            }
            if (scatter > 0) {
                // Outward from the body's centre line, plus a random direction per cube.
                double ox = x + (DissolveMath.hash(i, 8) - 0.5);
                double oy = (mode == Mode.HAND ? 0 : y - height / 2) + (DissolveMath.hash(i, 9) - 0.5);
                double oz = z + (DissolveMath.hash(i, 10) - 0.5);
                double length = Math.sqrt(ox * ox + oy * oy + oz * oz);
                if (length > 1e-4) {
                    double reach = scatter * SCATTER * (0.4 + 0.6 * DissolveMath.hash(i, 11)) / length;
                    x += ox * reach;
                    y += oy * reach;
                    z += oz * reach;
                }
            }
            if (!OBSTACLES.isEmpty()) {
                Vec3 point = new Vec3(x, y, z);
                for (AABB box : OBSTACLES) {
                    point = DissolveMath.deflect(point, box, DEFLECT_MARGIN + half);
                }
                x = point.x;
                y = point.y;
                z = point.z;
            }
            cube(out, pose, (float) x, (float) y, (float) z, half, cubeColours[i], packedLight, overlay, allFaces);
        }
    }

    /**
     * Hitboxes of living entities near the player, moved into cube space (relative to the rendered position). Other
     * dissolved players and invisible or spectating entities are left out.
     */
    private static void collectObstacles(AbstractClientPlayer player, PlayerRenderer renderer, float partialTick) {
        Vec3 offset = renderer.getRenderOffset(player, partialTick);
        double originX = Mth.lerp(partialTick, player.xo, player.getX()) + offset.x;
        double originY = Mth.lerp(partialTick, player.yo, player.getY()) + offset.y;
        double originZ = Mth.lerp(partialTick, player.zo, player.getZ()) + offset.z;
        AABB reach = player.getBoundingBox().inflate(DEFLECT_RADIUS);
        for (LivingEntity entity : player.level().getEntitiesOfClass(LivingEntity.class, reach, e -> e != player
                && !e.isSpectator() && !e.isInvisible() && !(e instanceof Player other && DissolvedState.isDissolved(other)))) {
            double ex = Mth.lerp(partialTick, entity.xo, entity.getX()) - entity.getX();
            double ey = Mth.lerp(partialTick, entity.yo, entity.getY()) - entity.getY();
            double ez = Mth.lerp(partialTick, entity.zo, entity.getZ()) - entity.getZ();
            OBSTACLES.add(entity.getBoundingBox().move(ex - originX, ey - originY, ez - originZ));
        }
    }

    /** An axis-aligned cube in cube space, drawn through {@code pose}; only the faces seen from {@link #CAMERA} unless {@code allFaces}. */
    private static void cube(VertexConsumer out, Matrix4f pose, float x, float y, float z, float half, int colour, int light,
                             int overlay, boolean allFaces) {
        pose.transformPosition(x, y, z, SCRATCH);
        float cx = SCRATCH.x, cy = SCRATCH.y, cz = SCRATCH.z;
        CENTRE[0] = x;
        CENTRE[1] = y;
        CENTRE[2] = z;
        for (int axis = 0; axis < 3; axis++) {
            for (int sign = 1; sign >= -1; sign -= 2) {
                if (!allFaces && (CAMERA[axis] - CENTRE[axis]) * sign <= half) {
                    continue;
                }
                int b = (axis + 1) % 3, c = (axis + 2) % 3;
                Vector3f normal = NORMALS[axis * 2 + (sign > 0 ? 0 : 1)];
                for (int corner = 0; corner < 4; corner++) {
                    CORNER[axis] = sign * half;
                    CORNER[b] = (corner == 1 || corner == 2 ? half : -half) * sign;
                    CORNER[c] = corner >= 2 ? half : -half;
                    out.addVertex(cx + AXES[0].x * CORNER[0] + AXES[1].x * CORNER[1] + AXES[2].x * CORNER[2],
                            cy + AXES[0].y * CORNER[0] + AXES[1].y * CORNER[1] + AXES[2].y * CORNER[2],
                            cz + AXES[0].z * CORNER[0] + AXES[1].z * CORNER[1] + AXES[2].z * CORNER[2],
                            colour, 0.5f, 0.5f, overlay, light, normal.x, normal.y, normal.z);
                }
            }
        }
    }
}
