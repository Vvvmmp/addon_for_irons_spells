package dev.ironsaddon.client.dissolve;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.ironsaddon.IronsAddon;
import dev.ironsaddon.client.ClientState;
import dev.ironsaddon.deep.DissolveMath;
import dev.ironsaddon.deep.DissolvedState;
import it.unimi.dsi.fastutil.HashCommon;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import dev.ironsaddon.mixin.client.ItemInHandRendererInvoker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Draws a dissolved player as a cloud of small cubes in the real colours of what would be drawn: the body is rendered
 * into a {@link QuadCapture} instead of the screen, each captured quad is cut into cells of about one skin pixel, and
 * each cell becomes a cube coloured by the texture pixel at its centre. Where layers lie on top of each other (the hat
 * over the head, armour over the body) only the outer layer's cube is kept. Per frame each cube jitters, a few cubes
 * trail behind along the path the body really took, the cubes scatter during the crumble/reveal transitions and part
 * around nearby entities' bodies.
 * Everything is recomputed per frame from the captured quads (no per-frame texture reads) into reused arrays.
 */
public final class DissolveRenderer {
    // Tuning, all in one place. Lengths in blocks, times in ticks.
    /** Cube edge: one skin pixel. */
    static final float CUBE_SIZE = 1 / 16f;
    /** Fraction of a cell a cube fills: the small gap shows the body is made of separate cubes. */
    static final float CUBE_FILL = 0.85f;
    static final float JITTER = 0.015f;
    /** How many ticks the furthest stragglers lag behind; most cubes lag far less and hold the body's shape. */
    static final float TRAIL_TICKS = 8;
    /** The soft cap, in blocks, on how far a straggler trails: fast flight would otherwise stretch the cloud. */
    static final double TRAIL_REACH = 1.5;
    /** Skews the lags towards 0: the higher, the fewer stragglers. */
    static final double TRAIL_SKEW = 2.5;
    /** Peak outward distance of the crumble and reveal scatter. */
    static final float SCATTER = 0.6f;
    static final double DEFLECT_RADIUS = 4;
    static final double DEFLECT_MARGIN = 0.05;
    /** Width of the zone around an entity's body in which the parted cubes ease back to where they belong. */
    static final double DEFLECT_SOFT = 0.3;
    /** Crumbling into cubes; the cubes fly out and settle into the body's shape. */
    public static final int DISSOLVE_TICKS = 10;
    /** Revealing; the cubes burst out and fly together into the body, then the normal body is drawn. */
    public static final int REVEAL_TICKS = 6;
    /** Faster per-tick motion is a teleport, not a trail. */
    private static final double MAX_TRAIL_SPEED = 2;
    /** Ticks of position history per player: the longest lag, plus the partial tick and one for interpolation. */
    private static final int HISTORY = (int) TRAIL_TICKS + 3;
    /** Cubes of different quads closer than this are the same spot drawn by two layers: the later (outer) one wins. */
    private static final float SAME_SPOT = 1.2f * CUBE_SIZE;
    /** How far past its edges a quad still covers a cube of a layer under it: well under a pixel of a held item. */
    private static final float COVER_MARGIN = 0.1f * CUBE_SIZE;
    /** Quads with an edge shorter than this are degenerate (flat cubes). */
    private static final float MIN_EDGE = 0.005f;
    private static final int MAX_CELLS_PER_EDGE = 32;
    private static final int MAX_CUBES = 12000;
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
    private static int[] cubeColours = new int[1024]; // 0 for a cube replaced by an outer layer's
    private static int[] cubeQuads = new int[1024];
    private static int[] cubeNext = new int[1024]; // next cube in the same grid cell, or -1

    // Grid of SAME_SPOT-sized cells over the cubes of the current frame, open addressing, cleared by generation.
    private static final int GRID_SIZE = 1 << 15;
    private static final long[] GRID_KEYS = new long[GRID_SIZE];
    private static final int[] GRID_HEADS = new int[GRID_SIZE];
    private static final int[] GRID_STAMPS = new int[GRID_SIZE];
    private static int gridGeneration;

    /** Recent tick positions of each dissolved player in view, newest first, for the trail. */
    private static final Int2ObjectOpenHashMap<Trail> TRAILS = new Int2ObjectOpenHashMap<>();
    private static final int MAX_TRAILS = 128;

    private static final Matrix4f INVERSE = new Matrix4f();
    private static final Vector3f SCRATCH = new Vector3f();
    // Per captured quad, 9 floats each (three unit axes): the quad's frame in cube space, drawn through the pose, and
    // as lighting normals. Cubes take the frame of their quad, so they turn with the body and the limbs.
    private static float[] quadAxes = new float[9 * 256];
    private static float[] posedAxes = new float[9 * 256];
    private static float[] posedNormals = new float[9 * 256];
    private static final float[] CORNER = new float[3];
    private static final float[] CAMERA = new float[3];
    private static final List<AABB> OBSTACLES = new ArrayList<>();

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

    /** The first-person hand holding an item: arm and item together. */
    public static void renderHandWithItem(AbstractClientPlayer player, InteractionHand hand, ItemStack stack, float pitch,
                                          float swingProgress, float equipProgress, PoseStack poseStack,
                                          MultiBufferSource buffers, int packedLight, float partialTick, float scatter) {
        ItemInHandRendererInvoker hands = (ItemInHandRendererInvoker) Minecraft.getInstance().getEntityRenderDispatcher()
                .getItemInHandRenderer();
        if (!(Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(player) instanceof PlayerRenderer renderer)) {
            return;
        }
        capture(poseStack.last().pose(), () -> hands.irons_addon$renderArmWithItem(player, partialTick, pitch, hand,
                swingProgress, stack, equipProgress, poseStack, CAPTURE, packedLight));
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
        if (++gridGeneration == 0) {
            Arrays.fill(GRID_STAMPS, 0);
            gridGeneration = 1;
        }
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
            quadFrame(quad, pos, p, edgeS, edgeT);
            int cellsS = cells(edgeS);
            int cellsT = cells(edgeT);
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
                            half, multiply(colour, tint), quad, edgeS, edgeT);
                    if (cubeCount >= MAX_CUBES) {
                        return;
                    }
                }
            }
        }
    }

    /**
     * Adds a cube, first hiding every cube of an earlier quad within {@link #SAME_SPOT} that this quad covers: layers
     * are drawn inside out (head before hat, body before armour), so the later cube is the one on the outside. Only a
     * covering quad hides: the one-pixel edge faces of a flat item lie side by side and would erase each other.
     */
    private static void addCube(float x, float y, float z, float half, int colour, int quad, float edgeS, float edgeT) {
        if (cubeCount == cubeColours.length) {
            cubes = Arrays.copyOf(cubes, cubeCount * 8);
            cubeColours = Arrays.copyOf(cubeColours, cubeCount * 2);
            cubeQuads = Arrays.copyOf(cubeQuads, cubeCount * 2);
            cubeNext = Arrays.copyOf(cubeNext, cubeCount * 2);
        }
        int minX = cell(x - SAME_SPOT), maxX = cell(x + SAME_SPOT);
        int minY = cell(y - SAME_SPOT), maxY = cell(y + SAME_SPOT);
        int minZ = cell(z - SAME_SPOT), maxZ = cell(z + SAME_SPOT);
        for (int gx = minX; gx <= maxX; gx++) {
            for (int gy = minY; gy <= maxY; gy++) {
                for (int gz = minZ; gz <= maxZ; gz++) {
                    int slot = findSlot(gx, gy, gz);
                    if (GRID_STAMPS[slot] != gridGeneration) {
                        continue;
                    }
                    for (int other = GRID_HEADS[slot]; other >= 0; other = cubeNext[other]) {
                        if (cubeColours[other] == 0 || cubeQuads[other] == quad) {
                            continue;
                        }
                        int o = other * 4;
                        float dx = cubes[o] - x, dy = cubes[o + 1] - y, dz = cubes[o + 2] - z;
                        if (dx * dx + dy * dy + dz * dz < SAME_SPOT * SAME_SPOT && DissolveMath.covers(quadAxes,
                                quad * 9, CAPTURE.positions, quad * 12, edgeS, edgeT, cubeQuads[other] * 9,
                                cubes[o], cubes[o + 1], cubes[o + 2], COVER_MARGIN)) {
                            cubeColours[other] = 0;
                        }
                    }
                }
            }
        }
        int c = cubeCount * 4;
        cubes[c] = x;
        cubes[c + 1] = y;
        cubes[c + 2] = z;
        cubes[c + 3] = half;
        cubeColours[cubeCount] = colour;
        cubeQuads[cubeCount] = quad;
        int slot = findSlot(cell(x), cell(y), cell(z));
        if (GRID_STAMPS[slot] != gridGeneration) {
            GRID_STAMPS[slot] = gridGeneration;
            GRID_KEYS[slot] = key(cell(x), cell(y), cell(z));
            GRID_HEADS[slot] = -1;
        }
        cubeNext[cubeCount] = GRID_HEADS[slot];
        GRID_HEADS[slot] = cubeCount++;
    }

    /** The quad's unit axes in cube space: along its first edge, along its second edge, and their cross product. */
    private static void quadFrame(int quad, float[] pos, int p, float edgeS, float edgeT) {
        if (quadAxes.length < (quad + 1) * 9) {
            int size = Math.max(quadAxes.length * 2, (quad + 1) * 9);
            quadAxes = Arrays.copyOf(quadAxes, size);
            posedAxes = Arrays.copyOf(posedAxes, size);
            posedNormals = Arrays.copyOf(posedNormals, size);
        }
        int a = quad * 9;
        float ux = (pos[p + 3] - pos[p]) / edgeS, uy = (pos[p + 4] - pos[p + 1]) / edgeS, uz = (pos[p + 5] - pos[p + 2]) / edgeS;
        float vx = (pos[p + 6] - pos[p + 3]) / edgeT, vy = (pos[p + 7] - pos[p + 4]) / edgeT, vz = (pos[p + 8] - pos[p + 5]) / edgeT;
        float nx = uy * vz - uz * vy, ny = uz * vx - ux * vz, nz = ux * vy - uy * vx;
        float n = Mth.sqrt(nx * nx + ny * ny + nz * nz);
        if (n < 1e-6f) {
            nx = 0;
            ny = 1;
            nz = 0;
            n = 1;
        }
        quadAxes[a] = ux;
        quadAxes[a + 1] = uy;
        quadAxes[a + 2] = uz;
        quadAxes[a + 3] = vx;
        quadAxes[a + 4] = vy;
        quadAxes[a + 5] = vz;
        quadAxes[a + 6] = nx / n;
        quadAxes[a + 7] = ny / n;
        quadAxes[a + 8] = nz / n;
    }

    /**
     * Cells along an edge. The player model is scaled by 0.9375, so an 8-pixel edge (the head, the body's width) is
     * exactly 7.5 cells; the capture's round trip through the pose adds float noise that moves with the camera, and a
     * plain round would flip between 7 and 8 from frame to frame, rebuilding the whole face. The bias rounds .5 up
     * every time.
     */
    private static int cells(float edge) {
        return Mth.clamp(Math.round(edge / CUBE_SIZE + 0.01f), 1, MAX_CELLS_PER_EDGE);
    }

    private static int cell(float v) {
        return Mth.floor(v / SAME_SPOT);
    }

    private static long key(int gx, int gy, int gz) {
        return (gx & 0x1FFFFFL) << 42 | (gy & 0x1FFFFFL) << 21 | gz & 0x1FFFFFL;
    }

    /** The grid slot holding cell (gx, gy, gz) in this generation, or the empty slot where it would go. */
    private static int findSlot(int gx, int gy, int gz) {
        long key = key(gx, gy, gz);
        int slot = (int) HashCommon.mix(key) & (GRID_SIZE - 1);
        while (GRID_STAMPS[slot] == gridGeneration && GRID_KEYS[slot] != key) {
            slot = slot + 1 & GRID_SIZE - 1;
        }
        return slot;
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

        // World only: the path the body took (for the trail) and the nearby hitboxes (to flow around).
        Trail trail = null;
        double nowAge = 1 - partialTick;
        double nowX = 0, nowY = 0, nowZ = 0;
        OBSTACLES.clear();
        if (mode == Mode.WORLD) {
            trail = trail(player);
            nowX = trail.at(nowAge, 0);
            nowY = trail.at(nowAge, 1);
            nowZ = trail.at(nowAge, 2);
            collectObstacles(player, renderer, partialTick);
        }

        Matrix4f pose = poseStack.last().pose();
        PoseStack.Pose last = poseStack.last();
        int quads = Math.min(CAPTURE.quadCount, quadAxes.length / 9);
        for (int a = 0; a < quads * 9; a += 3) {
            pose.transformDirection(quadAxes[a], quadAxes[a + 1], quadAxes[a + 2], SCRATCH);
            posedAxes[a] = SCRATCH.x;
            posedAxes[a + 1] = SCRATCH.y;
            posedAxes[a + 2] = SCRATCH.z;
            last.transformNormal(quadAxes[a], quadAxes[a + 1], quadAxes[a + 2], SCRATCH);
            posedNormals[a] = SCRATCH.x;
            posedNormals[a + 1] = SCRATCH.y;
            posedNormals[a + 2] = SCRATCH.z;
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
            if (cubeColours[i] == 0) {
                continue;
            }
            int c = i * 4;
            double x = cubes[c], y = cubes[c + 1], z = cubes[c + 2];
            float half = cubes[c + 3];
            Vec3 jitter = DissolveMath.jitter(i, time, JITTER);
            x += jitter.x;
            y += jitter.y;
            z += jitter.z;
            if (trail != null) {
                // Each cube is where the body was a moment ago: most only just, a few stragglers (more of them low
                // down) further back along the real path, so they stream behind and catch up when the body stops.
                double lag = TRAIL_TICKS * Math.pow(DissolveMath.hash(i, 7), TRAIL_SKEW)
                        * (0.4 + 0.6 * DissolveMath.trailLag(cubes[c + 1], height));
                double age = nowAge + lag;
                double tx = trail.at(age, 0) - nowX, ty = trail.at(age, 1) - nowY, tz = trail.at(age, 2) - nowZ;
                double keep = DissolveMath.trailScale(Math.sqrt(tx * tx + ty * ty + tz * tz), TRAIL_REACH);
                x += tx * keep;
                y += ty * keep;
                z += tz * keep;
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
                double angle = DissolveMath.hash(i, 12) * Mth.TWO_PI;
                for (AABB box : OBSTACLES) {
                    point = DissolveMath.flowAround(point, box, DEFLECT_MARGIN + half, DEFLECT_SOFT, angle);
                }
                x = point.x;
                y = point.y;
                z = point.z;
            }
            cube(out, pose, (float) x, (float) y, (float) z, half, cubeQuads[i] * 9, cubeColours[i], packedLight, overlay,
                    allFaces);
        }
    }

    /** Forgets every trail: on leaving a world, where entity ids start over. */
    public static void clearTrails() {
        TRAILS.clear();
    }

    /** The player's trail, with this tick's position recorded. */
    private static Trail trail(Player player) {
        if (TRAILS.size() > MAX_TRAILS) {
            TRAILS.clear();
        }
        Trail trail = TRAILS.computeIfAbsent(player.getId(), id -> new Trail());
        trail.record(player.tickCount, player.getX(), player.getY(), player.getZ());
        return trail;
    }

    /** The last {@link #HISTORY} tick positions of one player, newest first. */
    private static final class Trail {
        private final double[] positions = new double[3 * HISTORY];
        private int tick = Integer.MIN_VALUE;

        void record(int now, double x, double y, double z) {
            if (now == tick) {
                return;
            }
            double dx = x - positions[0], dy = y - positions[1], dz = z - positions[2];
            if (now == tick + 1 && dx * dx + dy * dy + dz * dz <= MAX_TRAIL_SPEED * MAX_TRAIL_SPEED) {
                System.arraycopy(positions, 0, positions, 3, positions.length - 3);
            } else {
                // First sight, a gap or a teleport: no trail yet.
                for (int i = 3; i < positions.length; i += 3) {
                    positions[i] = x;
                    positions[i + 1] = y;
                    positions[i + 2] = z;
                }
            }
            positions[0] = x;
            positions[1] = y;
            positions[2] = z;
            tick = now;
        }

        /** Coordinate {@code axis} of the position {@code age} ticks ago, interpolated; clamped to the oldest. */
        double at(double age, int axis) {
            double clamped = Mth.clamp(age, 0, HISTORY - 1);
            int i = Math.min((int) clamped, HISTORY - 2);
            return Mth.lerp(clamped - i, positions[i * 3 + axis], positions[(i + 1) * 3 + axis]);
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

    /**
     * A cube in cube space with the edges of its quad's frame ({@code frame} indexes the per-quad arrays), drawn through
     * {@code pose}; only the faces seen from {@link #CAMERA} unless {@code allFaces}.
     */
    private static void cube(VertexConsumer out, Matrix4f pose, float x, float y, float z, float half, int frame,
                             int colour, int light, int overlay, boolean allFaces) {
        pose.transformPosition(x, y, z, SCRATCH);
        float cx = SCRATCH.x, cy = SCRATCH.y, cz = SCRATCH.z;
        float tx = CAMERA[0] - x, ty = CAMERA[1] - y, tz = CAMERA[2] - z;
        float[] axes = posedAxes;
        int f = frame;
        for (int axis = 0; axis < 3; axis++) {
            int k = f + axis * 3;
            float towards = tx * quadAxes[k] + ty * quadAxes[k + 1] + tz * quadAxes[k + 2];
            for (int sign = 1; sign >= -1; sign -= 2) {
                if (!allFaces && towards * sign <= half) {
                    continue;
                }
                int b = (axis + 1) % 3, c = (axis + 2) % 3;
                for (int corner = 0; corner < 4; corner++) {
                    CORNER[axis] = sign * half;
                    CORNER[b] = (corner == 1 || corner == 2 ? half : -half) * sign;
                    CORNER[c] = corner >= 2 ? half : -half;
                    out.addVertex(cx + axes[f] * CORNER[0] + axes[f + 3] * CORNER[1] + axes[f + 6] * CORNER[2],
                            cy + axes[f + 1] * CORNER[0] + axes[f + 4] * CORNER[1] + axes[f + 7] * CORNER[2],
                            cz + axes[f + 2] * CORNER[0] + axes[f + 5] * CORNER[1] + axes[f + 8] * CORNER[2],
                            colour, 0.5f, 0.5f, overlay, light, sign * posedNormals[k], sign * posedNormals[k + 1],
                            sign * posedNormals[k + 2]);
                }
            }
        }
    }
}
