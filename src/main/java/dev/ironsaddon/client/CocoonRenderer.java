package dev.ironsaddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.ironsaddon.cocoon.Cocoon;
import dev.ironsaddon.deep.CocoonMath;
import dev.ironsaddon.registry.AddonEffects;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.RenderLivingEvent;

/**
 * The living Stasis Cocoon: helical sculk-vein strips that pulse with the Warden's double heartbeat, around a mob in
 * Stasis (with ground cracks, orbiting souls and a petal-like release) and, small, behind a carrying player (swaying,
 * on a thin teal thread, leaving a faint trail).
 */
public final class CocoonRenderer {
    private static final ResourceLocation VEIN = ResourceLocation.withDefaultNamespace("textures/block/sculk_vein.png");
    /** The texture is four 16x16 animation frames stacked; one texel in v. */
    private static final float TEXEL_V = 1 / 64f;
    /** A bright cyan texel of the first frame (column 2, row 8): the thread's solid colour. */
    private static final float THREAD_U = 2.5f / 16, THREAD_V = 8.5f / 64;

    private static final int STRIPS = 6;
    private static final int SEGMENTS = 14;
    private static final float STRIP_HALF_WIDTH = 0.06f;
    /** Turns each strip makes from the bottom pole to the top pole. */
    private static final float TURNS = 0.75f;
    /** Blocks per texture repeat along a strip (16 texels: about 32 texels per block, like 4 texels across). */
    private static final float TEXTURE_LENGTH = 0.5f;
    private static final float TWO_PI = Mth.TWO_PI;

    private static final int RELEASE_TICKS = 10;
    private static final int CRACK_FADE_TICKS = 20;
    private static final int CRACK_RIM = 10;
    /** About one soul per this many ticks per cocoon. */
    private static final int SOUL_INTERVAL = 25;
    private static final double PARTICLE_RANGE_SQR = 48 * 48;

    /** The carried cocoon: a zombie-sized cocoon at this scale. */
    private static final float CARRIED_SCALE = 0.6f;
    private static final float CARRIED_WIDTH = 0.6f, CARRIED_HEIGHT = 1.5f;
    /** Height of the carried cocoon's top (where the thread ties on) above the player's feet. */
    private static final float CARRIED_TOP = 1.55f;
    private static final float BOB = 0.08f;
    private static final float SWAY_DEGREES = 8;
    private static final float THREAD_HALF_WIDTH = 0.015f;
    private static final float THREAD_SAG = 0.3f;
    private static final int THREAD_SEGMENTS = 8;
    private static final int TRAIL_INTERVAL = 8;

    /** Mobs seen in Stasis, by entity id: when first seen, and when the Stasis ended (-1 = still frozen). */
    private static final Int2ObjectOpenHashMap<Tracked> TRACKED = new Int2ObjectOpenHashMap<>();
    private static ClientLevel trackedLevel;

    // Scratch for one strip, render thread only: points, outward normals, half-width vectors, length so far.
    private static final float[] PX = new float[SEGMENTS + 1], PY = new float[SEGMENTS + 1], PZ = new float[SEGMENTS + 1];
    private static final float[] NX = new float[SEGMENTS + 1], NZ = new float[SEGMENTS + 1];
    private static final float[] WX = new float[SEGMENTS + 1], WY = new float[SEGMENTS + 1], WZ = new float[SEGMENTS + 1];
    private static final float[] LEN = new float[SEGMENTS + 1];

    private static final class Tracked {
        long seenAt;
        long releasedAt = -1;

        Tracked(long seenAt) {
            this.seenAt = seenAt;
        }
    }

    private CocoonRenderer() {
    }

    // ---- Standing cocoon ----

    public static void onRenderLiving(RenderLivingEvent.Post<?, ?> event) {
        LivingEntity entity = event.getEntity();
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || entity.level() != level) {
            return;
        }
        boolean stasis = entity.hasEffect(AddonEffects.STASIS);
        long gameTime = level.getGameTime();
        Tracked tracked = TRACKED.get(entity.getId());
        if (tracked == null) {
            if (!stasis) {
                return;
            }
            syncLevel(level);
            tracked = new Tracked(gameTime);
            TRACKED.put(entity.getId(), tracked);
        }
        update(tracked, entity, stasis, gameTime);
        float time = gameTime + event.getPartialTick();
        float open = tracked.releasedAt < 0 ? 0 : (time - tracked.releasedAt) / RELEASE_TICKS;
        if (open >= 1) {
            return;
        }
        float fade = 1 - open;
        float beat = CocoonMath.heartbeat(time + phase(entity.getId()));
        float radius = entity.getBbWidth() * 0.5f * Mth.SQRT_OF_TWO + 0.12f; // past the box's corners
        float bottom = -0.08f;
        float top = entity.getBbHeight() + 0.2f;
        PoseStack.Pose pose = event.getPoseStack().last();
        MultiBufferSource buffers = event.getMultiBufferSource();
        int light = event.getPackedLight();

        VertexConsumer base = buffers.getBuffer(RenderType.entityTranslucent(VEIN));
        strips(base, pose, light, radius, bottom, top, open, beat, 255, 255, 255, (int) (235 * fade), false);
        if (open == 0) {
            float ground = groundBelow(level, entity, event.getPartialTick());
            if (!Float.isNaN(ground)) {
                float grow = Math.min(1, (time - tracked.seenAt) / CRACK_FADE_TICKS);
                cracks(base, pose, light, (radius + 0.6f) * (0.35f + 0.65f * grow), ground, grow);
            }
        }
        // Glow: 0.4 + 0.6 x heartbeat, so the veins light up on each beat and stay dim between.
        int glow = (int) (255 * (0.4f + 0.6f * beat) * fade);
        strips(buffers.getBuffer(RenderType.eyes(VEIN)), pose, light, radius, bottom, top, open, beat, glow, glow, glow, 255, true);
    }

    /** Notices a release (or a fresh Stasis during one) for an entity in the map. */
    private static void update(Tracked tracked, LivingEntity entity, boolean stasis, long gameTime) {
        if (stasis && tracked.releasedAt >= 0) { // frozen again while opening: a new cocoon
            tracked.releasedAt = -1;
            tracked.seenAt = gameTime;
        } else if (!stasis && tracked.releasedAt < 0) {
            tracked.releasedAt = gameTime;
            crumble(entity);
        }
    }

    /** A few sculk crumbs burst outward as the petals open. */
    private static void crumble(LivingEntity entity) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || entity.distanceToSqr(mc.player) > PARTICLE_RANGE_SQR) {
            return;
        }
        RandomSource random = mc.level.random;
        BlockParticleOption crumb = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SCULK.defaultBlockState());
        double r = entity.getBbWidth() * 0.6 + 0.1;
        for (int i = 0; i < 10; i++) {
            double a = random.nextDouble() * TWO_PI;
            double dx = Math.cos(a), dz = Math.sin(a);
            mc.level.addParticle(crumb, entity.getX() + dx * r, entity.getY() + random.nextDouble() * entity.getBbHeight(),
                    entity.getZ() + dz * r, dx * 0.15, 0.05, dz * 0.15);
        }
    }

    /** Local y of the ground up to 3 blocks under the entity, or NaN if there is none. */
    private static float groundBelow(ClientLevel level, LivingEntity entity, float partialTick) {
        double y = Mth.lerp(partialTick, entity.yo, entity.getY());
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int i = 0; i < 3; i++) {
            pos.set(entity.getX(), y - 0.2 - i, entity.getZ());
            BlockState state = level.getBlockState(pos);
            VoxelShape shape = state.getCollisionShape(level, pos);
            if (!shape.isEmpty()) {
                return (float) (pos.getY() + shape.max(Direction.Axis.Y) - y) + 0.02f;
            }
        }
        return Float.NaN;
    }

    /** A flat round patch of sculk veins, opaque in the middle and fading to nothing at the rim. */
    private static void cracks(VertexConsumer out, PoseStack.Pose pose, int light, float radius, float y, float alpha) {
        int center = (int) (190 * alpha);
        for (int j = 0; j < CRACK_RIM; j++) {
            float a0 = j * TWO_PI / CRACK_RIM, a1 = (j + 1) * TWO_PI / CRACK_RIM;
            float x0 = Mth.cos(a0) * radius, z0 = Mth.sin(a0) * radius;
            float x1 = Mth.cos(a1) * radius, z1 = Mth.sin(a1) * radius;
            // A triangle as a quad with the centre twice; one texture repeat per block (v: a frame is 1/4 of the image).
            vertex(out, pose, 0, y, 0, 255, 255, 255, center, 0, 0, light, 0, 1, 0);
            vertex(out, pose, x1, y, z1, 255, 255, 255, 0, x1, z1 * 0.25f, light, 0, 1, 0);
            vertex(out, pose, x0, y, z0, 255, 255, 255, 0, x0, z0 * 0.25f, light, 0, 1, 0);
            vertex(out, pose, 0, y, 0, 255, 255, 255, center, 0, 0, light, 0, 1, 0);
        }
    }

    // ---- Strips ----

    /**
     * Six vein ribbons wound around a pod from {@code bottom} to {@code top}, half one way and half the other, with gaps
     * between them. {@code open} (0..1) peels them outward like petals; {@code beat} swells the pod a little.
     * {@code twoSided}: also the back faces (for culled render types).
     */
    private static void strips(VertexConsumer out, PoseStack.Pose pose, int light, float radius, float bottom, float top,
                               float open, float beat, int r, int g, int b, int a, boolean twoSided) {
        float height = top - bottom;
        int half = STRIPS / 2;
        for (int i = 0; i < STRIPS; i++) {
            int dir = (i & 1) == 0 ? 1 : -1;
            float phase = (i >> 1) * TWO_PI / half + (dir < 0 ? Mth.PI / half : 0);
            // The counter-wound strips sit a hair further out so the crossings do not flicker.
            float stripRadius = radius * (1 + 0.03f * beat) + (dir < 0 ? 0.015f : 0);
            for (int k = 0; k <= SEGMENTS; k++) {
                float s = (float) k / SEGMENTS;
                float theta = phase + dir * TURNS * TWO_PI * s;
                float cos = Mth.cos(theta), sin = Mth.sin(theta);
                float profile = Math.max(0.1f, Mth.sqrt(Mth.sin(Mth.PI * s))); // closes in at both poles
                float wobble = 1 + 0.06f * Mth.sin(3 * theta + i);
                float rad = stripRadius * profile * wobble + open * 1.5f * (radius + 0.4f) * s * s;
                PX[k] = cos * rad;
                PY[k] = bottom + height * s * (1 - 0.3f * open * s);
                PZ[k] = sin * rad;
                NX[k] = cos;
                NZ[k] = sin;
            }
            LEN[0] = 0;
            for (int k = 0; k <= SEGMENTS; k++) {
                int prev = Math.max(0, k - 1), next = Math.min(SEGMENTS, k + 1);
                float tx = PX[next] - PX[prev], ty = PY[next] - PY[prev], tz = PZ[next] - PZ[prev];
                // Across the ribbon: tangent x outward normal (normal has no y).
                float wx = ty * NZ[k], wy = tz * NX[k] - tx * NZ[k], wz = -ty * NX[k];
                float scale = STRIP_HALF_WIDTH / Math.max(1e-4f, Mth.sqrt(wx * wx + wy * wy + wz * wz));
                WX[k] = wx * scale;
                WY[k] = wy * scale;
                WZ[k] = wz * scale;
                if (k > 0) {
                    float dx = PX[k] - PX[k - 1], dy = PY[k] - PY[k - 1], dz = PZ[k] - PZ[k - 1];
                    LEN[k] = LEN[k - 1] + Mth.sqrt(dx * dx + dy * dy + dz * dz);
                }
            }
            // Each strip takes its own 4-texel-wide band of the first frame.
            float v0 = (i * 3 % 12) * TEXEL_V, v1 = v0 + 4 * TEXEL_V;
            for (int k = 0; k < SEGMENTS; k++) {
                int n = k + 1;
                float u0 = LEN[k] / TEXTURE_LENGTH, u1 = LEN[n] / TEXTURE_LENGTH;
                vertex(out, pose, PX[k] - WX[k], PY[k] - WY[k], PZ[k] - WZ[k], r, g, b, a, u0, v0, light, NX[k], 0, NZ[k]);
                vertex(out, pose, PX[k] + WX[k], PY[k] + WY[k], PZ[k] + WZ[k], r, g, b, a, u0, v1, light, NX[k], 0, NZ[k]);
                vertex(out, pose, PX[n] + WX[n], PY[n] + WY[n], PZ[n] + WZ[n], r, g, b, a, u1, v1, light, NX[n], 0, NZ[n]);
                vertex(out, pose, PX[n] - WX[n], PY[n] - WY[n], PZ[n] - WZ[n], r, g, b, a, u1, v0, light, NX[n], 0, NZ[n]);
                if (twoSided) {
                    vertex(out, pose, PX[n] - WX[n], PY[n] - WY[n], PZ[n] - WZ[n], r, g, b, a, u1, v0, light, -NX[n], 0, -NZ[n]);
                    vertex(out, pose, PX[n] + WX[n], PY[n] + WY[n], PZ[n] + WZ[n], r, g, b, a, u1, v1, light, -NX[n], 0, -NZ[n]);
                    vertex(out, pose, PX[k] + WX[k], PY[k] + WY[k], PZ[k] + WZ[k], r, g, b, a, u0, v1, light, -NX[k], 0, -NZ[k]);
                    vertex(out, pose, PX[k] - WX[k], PY[k] - WY[k], PZ[k] - WZ[k], r, g, b, a, u0, v0, light, -NX[k], 0, -NZ[k]);
                }
            }
        }
    }

    private static void vertex(VertexConsumer out, PoseStack.Pose pose, float x, float y, float z, int r, int g, int b, int a,
                               float u, float v, int light, float nx, float ny, float nz) {
        out.addVertex(pose, x, y, z).setColor(r, g, b, a).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(light).setNormal(pose, nx, ny, nz);
    }

    /** Desynchronises neighbouring cocoons' heartbeats. */
    private static float phase(int entityId) {
        return (entityId * 7) % (int) CocoonMath.HEARTBEAT_PERIOD;
    }

    // ---- Carried cocoon ----

    /** The carried cocoon: no entity, small vein strips hanging 1.1 blocks behind each carrying player's back. */
    public static void onRenderLevel(RenderLevelStageEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || mc.level == null) {
            return;
        }
        float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 camera = event.getCamera().getPosition();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        RenderType base = RenderType.entityTranslucent(VEIN);
        RenderType glow = RenderType.eyes(VEIN);
        PoseStack poseStack = event.getPoseStack();
        float radius = CARRIED_WIDTH * 0.5f * Mth.SQRT_OF_TWO + 0.12f;
        float bottom = -0.08f, top = CARRIED_HEIGHT + 0.2f;
        boolean drawn = false;
        for (Player player : mc.level.players()) {
            if (!ClientState.isCarrying(player.getId()) || player.isSpectator()) {
                continue;
            }
            float time = mc.level.getGameTime() + partialTick + phase(player.getId());
            float beat = CocoonMath.heartbeat(time);
            float bodyYaw = Mth.rotLerp(partialTick, player.yBodyRotO, player.yBodyRot);
            double px = Mth.lerp(partialTick, player.xo, player.getX());
            double py = Mth.lerp(partialTick, player.yo, player.getY());
            double pz = Mth.lerp(partialTick, player.zo, player.getZ());
            // Behind = minus the facing direction (-sin yaw, 0, cos yaw).
            float backX = Mth.sin(bodyYaw * Mth.DEG_TO_RAD), backZ = -Mth.cos(bodyYaw * Mth.DEG_TO_RAD);
            double ax = px + backX * Cocoon.BEHIND;
            double ay = py + CARRIED_TOP + BOB * Mth.sin(time * TWO_PI / 50);
            double az = pz + backZ * Cocoon.BEHIND;
            int light = LevelRenderer.getLightColor(mc.level, BlockPos.containing(ax, ay - 0.5, az));

            poseStack.pushPose();
            poseStack.translate(ax - camera.x, ay - camera.y, az - camera.z);
            poseStack.mulPose(Axis.YP.rotationDegrees(-bodyYaw));
            poseStack.mulPose(Axis.ZP.rotationDegrees(CocoonMath.sway(time) * SWAY_DEGREES)); // swings from its top
            poseStack.scale(CARRIED_SCALE, CARRIED_SCALE, CARRIED_SCALE);
            poseStack.translate(0, -top, 0);
            strips(buffers.getBuffer(base), poseStack.last(), light, radius, bottom, top, 0, beat, 255, 255, 255, 235, false);
            int g = (int) (255 * (0.4f + 0.6f * beat));
            strips(buffers.getBuffer(glow), poseStack.last(), light, radius, bottom, top, 0, beat, g, g, g, 255, true);
            poseStack.popPose();

            // The thread: from the back at chest height to the cocoon's top, sagging.
            double chestY = py + player.getBbHeight() * 0.72;
            thread(buffers.getBuffer(glow), poseStack.last(), beat,
                    (float) (px + backX * 0.25 - camera.x), (float) (chestY - camera.y), (float) (pz + backZ * 0.25 - camera.z),
                    (float) (ax - camera.x), (float) (ay - camera.y), (float) (az - camera.z));
            drawn = true;
        }
        if (drawn) {
            buffers.endBatch(base);
            buffers.endBatch(glow);
        }
    }

    /** A thin camera-facing teal ribbon on a sagging curve from a to b (camera-relative), both faces. */
    private static void thread(VertexConsumer out, PoseStack.Pose pose, float beat,
                               float ax, float ay, float az, float bx, float by, float bz) {
        // Control point: the midpoint, pulled down; quadratic Bezier.
        float cx = (ax + bx) / 2, cy = (ay + by) / 2 - THREAD_SAG, cz = (az + bz) / 2;
        float k = 0.35f + 0.45f * beat;
        int r = (int) (60 * k), g = (int) (230 * k), b = (int) (210 * k);
        float lastX = ax, lastY = ay, lastZ = az, lastWx = 0, lastWy = 0, lastWz = 0;
        for (int i = 0; i <= THREAD_SEGMENTS; i++) {
            float t = (float) i / THREAD_SEGMENTS, m = 1 - t;
            float x = m * m * ax + 2 * m * t * cx + t * t * bx;
            float y = m * m * ay + 2 * m * t * cy + t * t * by;
            float z = m * m * az + 2 * m * t * cz + t * t * bz;
            // Tangent (derivative of the curve), crossed with the direction to the camera (-point).
            float tx = 2 * m * (cx - ax) + 2 * t * (bx - cx);
            float ty = 2 * m * (cy - ay) + 2 * t * (by - cy);
            float tz = 2 * m * (cz - az) + 2 * t * (bz - cz);
            float wx = ty * -z - tz * -y, wy = tz * -x - tx * -z, wz = tx * -y - ty * -x;
            float scale = THREAD_HALF_WIDTH / Math.max(1e-4f, Mth.sqrt(wx * wx + wy * wy + wz * wz));
            wx *= scale;
            wy *= scale;
            wz *= scale;
            if (i > 0) {
                threadQuad(out, pose, r, g, b, lastX - lastWx, lastY - lastWy, lastZ - lastWz, lastX + lastWx, lastY + lastWy,
                        lastZ + lastWz, x + wx, y + wy, z + wz, x - wx, y - wy, z - wz);
            }
            lastX = x;
            lastY = y;
            lastZ = z;
            lastWx = wx;
            lastWy = wy;
            lastWz = wz;
        }
    }

    private static void threadQuad(VertexConsumer out, PoseStack.Pose pose, int r, int g, int b, float... c) {
        int light = LightTexture.FULL_BRIGHT;
        for (int pass = 0; pass < 2; pass++) { // front, then back (eyes culls back faces)
            for (int j = 0; j < 4; j++) {
                int q = pass == 0 ? j : 3 - j;
                vertex(out, pose, c[q * 3], c[q * 3 + 1], c[q * 3 + 2], r, g, b, 255, THREAD_U, THREAD_V, light, 0, 1, 0);
            }
        }
    }

    // ---- Ticking: release bookkeeping and particles ----

    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.player == null) {
            clear();
            return;
        }
        syncLevel(level);
        if (mc.isPaused()) {
            return;
        }
        long gameTime = level.getGameTime();
        RandomSource random = level.random;
        ObjectIterator<Int2ObjectMap.Entry<Tracked>> it = TRACKED.int2ObjectEntrySet().iterator();
        while (it.hasNext()) {
            Int2ObjectMap.Entry<Tracked> entry = it.next();
            Tracked tracked = entry.getValue();
            Entity entity = level.getEntity(entry.getIntKey());
            if (!(entity instanceof LivingEntity living) || entity.isRemoved()) {
                it.remove();
                continue;
            }
            boolean stasis = living.hasEffect(AddonEffects.STASIS);
            update(tracked, living, stasis, gameTime);
            if (tracked.releasedAt >= 0 && gameTime - tracked.releasedAt >= RELEASE_TICKS) {
                it.remove();
            } else if (stasis && random.nextInt(SOUL_INTERVAL) == 0 && living.distanceToSqr(mc.player) <= PARTICLE_RANGE_SQR) {
                orbitSoul(level, living, random);
            }
        }
        for (Player player : level.players()) {
            if (ClientState.isCarrying(player.getId()) && !player.isSpectator()
                    && (player.tickCount + player.getId()) % TRAIL_INTERVAL == 0
                    && player.getDeltaMovement().horizontalDistanceSqr() + Mth.square(player.getX() - player.xo)
                    + Mth.square(player.getZ() - player.zo) > 1e-4
                    && player.distanceToSqr(mc.player) <= PARTICLE_RANGE_SQR) {
                float yaw = player.yBodyRot * Mth.DEG_TO_RAD;
                level.addParticle(random.nextBoolean() ? ParticleTypes.SCULK_SOUL : ParticleTypes.SCULK_CHARGE_POP,
                        player.getX() + Mth.sin(yaw) * Cocoon.BEHIND, player.getY() + CARRIED_TOP - 0.5,
                        player.getZ() - Mth.cos(yaw) * Cocoon.BEHIND, 0, 0.01, 0);
            }
        }
    }

    /** One soul drifting sideways around the cocoon, so a few of them circle it. */
    private static void orbitSoul(ClientLevel level, LivingEntity entity, RandomSource random) {
        double a = random.nextDouble() * TWO_PI;
        double r = entity.getBbWidth() * 0.5 * Mth.SQRT_OF_TWO + 0.35;
        double dx = Math.cos(a), dz = Math.sin(a);
        level.addParticle(ParticleTypes.SCULK_SOUL, entity.getX() + dx * r,
                entity.getY() + random.nextDouble() * entity.getBbHeight(), entity.getZ() + dz * r,
                -dz * 0.04, 0.005, dx * 0.04);
    }

    /** Entity ids belong to one level: forget them when the level changes. */
    private static void syncLevel(ClientLevel level) {
        if (level != trackedLevel) {
            TRACKED.clear();
            trackedLevel = level;
        }
    }

    private static void clear() {
        TRACKED.clear();
        trackedLevel = null;
    }

    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        clear();
    }
}
