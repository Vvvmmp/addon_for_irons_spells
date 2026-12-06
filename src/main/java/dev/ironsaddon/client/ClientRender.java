package dev.ironsaddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.ironsaddon.client.dissolve.DissolveRenderer;
import dev.ironsaddon.cocoon.Cocoon;
import dev.ironsaddon.registry.AddonEffects;
import dev.ironsaddon.siphon.UmbralSiphonEntity;
import com.mojang.blaze3d.shaders.FogShape;
import net.neoforged.neoforge.client.event.ViewportEvent;
import java.util.Optional;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.neoforged.neoforge.client.event.RenderArmEvent;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderLivingEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;

/** Client rendering: dissolved players as cubes (see {@link DissolveRenderer}), Stasis cocoons, Siphon fog. */
public final class ClientRender {
    private static final double SPARK_RANGE_SQR = 64 * 64;
    private static final int SPARK_INTERVAL = 10;
    /** First frame of the animated sculk strip (16x64, four frames). */
    private static final ResourceLocation SCULK = ResourceLocation.withDefaultNamespace("textures/block/sculk.png");
    private static final float SCULK_V = 0.25f;

    private ClientRender() {
    }

    /** A dissolved (or still revealing) player is drawn as a cloud of skin-coloured cubes instead of the body. */
    public static void onRenderPlayer(RenderPlayerEvent.Pre event) {
        if (DissolveRenderer.isCapturing() || !(event.getEntity() instanceof AbstractClientPlayer player)) {
            return; // the cube renderer's own pass through the body
        }
        float scatter = DissolveRenderer.scatter(player, event.getPartialTick());
        if (scatter >= 0) {
            event.setCanceled(true);
            DissolveRenderer.renderBody(player, event.getRenderer(), event.getPoseStack(), event.getMultiBufferSource(),
                    event.getPackedLight(), event.getPartialTick(), scatter);
        }
    }

    /** Held items stay hidden while dissolved; the empty main-hand arm is drawn as cubes by {@link #onRenderArm}. */
    public static void onRenderHand(RenderHandEvent event) {
        Player player = Minecraft.getInstance().player;
        if (player != null && !event.getItemStack().isEmpty() && DissolveRenderer.scatter(player, event.getPartialTick()) >= 0) {
            event.setCanceled(true);
        }
    }

    public static void onRenderArm(RenderArmEvent event) {
        AbstractClientPlayer player = event.getPlayer();
        if (DissolveRenderer.isCapturing()) {
            return;
        }
        float partialTick = Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false);
        float scatter = DissolveRenderer.scatter(player, partialTick);
        if (scatter >= 0 && Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(player) instanceof PlayerRenderer renderer) {
            event.setCanceled(true);
            DissolveRenderer.renderArm(player, renderer, event.getArm(), event.getPoseStack(), event.getMultiBufferSource(),
                    event.getPackedLight(), partialTick, scatter);
        }
    }

    /** A few teal sculk sparks flicker among a dissolved player's cubes: about one per {@link #SPARK_INTERVAL} ticks. */
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.isPaused()) {
            return;
        }
        RandomSource random = mc.level.random;
        for (Player player : mc.level.players()) {
            if (!ClientState.isDissolved(player.getId())
                    || player == mc.player && mc.options.getCameraType().isFirstPerson()
                    || player.distanceToSqr(mc.player) > SPARK_RANGE_SQR
                    || random.nextInt(SPARK_INTERVAL) != 0) {
                continue;
            }
            // The body's bounding box, so the sparks follow crouching and swimming.
            double width = player.getBbWidth();
            mc.level.addParticle(ParticleTypes.SCULK_CHARGE_POP,
                    player.getX() + (random.nextDouble() - 0.5) * width, player.getY() + random.nextDouble() * player.getBbHeight(),
                    player.getZ() + (random.nextDouble() - 0.5) * width, 0, 0.02, 0);
        }
    }

    /** A translucent sculk box around a mob in Stasis. */
    public static void onRenderLiving(RenderLivingEvent.Post<?, ?> event) {
        LivingEntity entity = event.getEntity();
        if (!entity.hasEffect(AddonEffects.STASIS)) {
            return;
        }
        float r = entity.getBbWidth() / 2 + 0.15f;
        float top = entity.getBbHeight() + 0.15f;
        box(event.getMultiBufferSource().getBuffer(RenderType.entityTranslucent(SCULK)), event.getPoseStack().last(),
                event.getPackedLight(), r, -0.05f, top);
    }

    /** A sculk box of half-width {@code r} from {@code bottom} to {@code top}, around the pose's origin. */
    private static void box(VertexConsumer out, PoseStack.Pose pose, int light, float r, float bottom, float top) {
        // Each face: normal, then four corners counter-clockwise seen from outside.
        quad(out, pose, light, 0, 0, -1, -r, bottom, -r, -r, top, -r, r, top, -r, r, bottom, -r);
        quad(out, pose, light, 0, 0, 1, r, bottom, r, r, top, r, -r, top, r, -r, bottom, r);
        quad(out, pose, light, -1, 0, 0, -r, bottom, r, -r, top, r, -r, top, -r, -r, bottom, -r);
        quad(out, pose, light, 1, 0, 0, r, bottom, -r, r, top, -r, r, top, r, r, bottom, r);
        quad(out, pose, light, 0, 1, 0, -r, top, -r, -r, top, r, r, top, r, r, top, -r);
        quad(out, pose, light, 0, -1, 0, -r, bottom, r, -r, bottom, -r, r, bottom, -r, r, bottom, r);
    }

    /** The carried cocoon: no entity, a sculk box hanging 1.1 blocks behind each carrying player's back. */
    public static void onRenderLevel(RenderLevelStageEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || mc.level == null) {
            return;
        }
        float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 camera = event.getCamera().getPosition();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        RenderType type = RenderType.entityTranslucent(SCULK);
        PoseStack poseStack = event.getPoseStack();
        boolean drawn = false;
        for (Player player : mc.level.players()) {
            if (!ClientState.isCarrying(player.getId()) || player.isSpectator()) {
                continue;
            }
            float bodyYaw = Mth.rotLerp(partialTick, player.yBodyRotO, player.yBodyRot);
            Vec3 back = Vec3.directionFromRotation(0, bodyYaw).scale(-Cocoon.BEHIND);
            double x = Mth.lerp(partialTick, player.xo, player.getX()) + back.x;
            double y = Mth.lerp(partialTick, player.yo, player.getY()) + 0.5;
            double z = Mth.lerp(partialTick, player.zo, player.getZ()) + back.z;
            poseStack.pushPose();
            poseStack.translate(x - camera.x, y - camera.y, z - camera.z);
            poseStack.mulPose(Axis.YP.rotationDegrees(-bodyYaw));
            int light = LevelRenderer.getLightColor(mc.level, BlockPos.containing(x, y, z));
            box(buffers.getBuffer(type), poseStack.last(), light, 0.35f, 0, 0.9f);
            poseStack.popPose();
            drawn = true;
        }
        if (drawn) {
            buffers.endBatch(type);
        }
    }

    private static void quad(VertexConsumer out, PoseStack.Pose pose, int light, float nx, float ny, float nz, float... corners) {
        float[] u = {0, 0, 1, 1};
        float[] v = {SCULK_V, 0, 0, SCULK_V};
        for (int i = 0; i < 4; i++) {
            out.addVertex(pose, corners[i * 3], corners[i * 3 + 1], corners[i * 3 + 2]).setColor(255, 255, 255, 190)
                    .setUv(u[i], v[i]).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
        }
    }

    /** Umbral Siphon fog colour #040B10. */
    private static final float FOG_R = 0x04 / 255f, FOG_G = 0x0B / 255f, FOG_B = 0x10 / 255f;
    /** How far a non-caster sees inside a Siphon zone; the caster sees 15. */
    private static final float FOG_OTHERS = 4.5f, FOG_CASTER = 15f;

    private static Optional<UmbralSiphonEntity> cameraZone(ViewportEvent event) {
        Minecraft mc = Minecraft.getInstance();
        return mc.level == null ? Optional.empty() : UmbralSiphonEntity.zoneAt(mc.level, event.getCamera().getPosition());
    }

    /** Dense spherical fog inside a Siphon zone: the caster sees 15 blocks, everyone else 4.5. */
    public static void onRenderFog(ViewportEvent.RenderFog event) {
        Optional<UmbralSiphonEntity> zone = cameraZone(event);
        Minecraft mc = Minecraft.getInstance();
        if (zone.isEmpty() || mc.player == null) {
            return;
        }
        boolean caster = zone.get().casterId().filter(mc.player.getUUID()::equals).isPresent();
        float far = Math.min(event.getFarPlaneDistance(), caster ? FOG_CASTER : FOG_OTHERS);
        event.setNearPlaneDistance(caster ? far * 0.35f : 0);
        event.setFarPlaneDistance(far);
        event.setFogShape(FogShape.SPHERE);
        event.setCanceled(true);
    }

    public static void onFogColor(ViewportEvent.ComputeFogColor event) {
        if (cameraZone(event).isPresent()) {
            event.setRed(FOG_R);
            event.setGreen(FOG_G);
            event.setBlue(FOG_B);
        }
    }

    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        ClientState.clear();
    }
}
