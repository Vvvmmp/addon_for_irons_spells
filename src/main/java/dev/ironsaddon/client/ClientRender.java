package dev.ironsaddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.ironsaddon.IronsAddon;
import dev.ironsaddon.burrow.Burrow;
import dev.ironsaddon.cocoon.Cocoon;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.client.event.RenderBlockScreenEffectEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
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

/** A dissolved player has no body: nothing of the player is rendered, a drifting cloud of particles is drawn instead. */
public final class ClientRender {
    private static final double CLOUD_RANGE_SQR = 64 * 64;
    /** First frame of the animated sculk strip (16x64, four frames). */
    private static final ResourceLocation SCULK = ResourceLocation.withDefaultNamespace("textures/block/sculk.png");
    private static final float SCULK_V = 0.25f;

    private ClientRender() {
    }

    public static void onRenderPlayer(RenderPlayerEvent.Pre event) {
        if (ClientState.isDissolved(event.getEntity().getId())) {
            event.setCanceled(true);
        }
    }

    public static void onRenderHand(RenderHandEvent event) {
        Player player = Minecraft.getInstance().player;
        if (player != null && ClientState.isDissolved(player.getId())) {
            event.setCanceled(true);
        }
    }

    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.isPaused()) {
            return;
        }
        burrowTick(mc);
        RandomSource random = mc.level.random;
        for (Player player : mc.level.players()) {
            if (!ClientState.isDissolved(player.getId())
                    || player == mc.player && mc.options.getCameraType().isFirstPerson()
                    || player.distanceToSqr(mc.player) > CLOUD_RANGE_SQR) {
                continue;
            }
            // The body's bounding box, so the cloud follows crouching and swimming.
            double width = player.getBbWidth();
            double height = player.getBbHeight();
            for (int i = 0; i < 2; i++) {
                mc.level.addParticle(ParticleTypes.LARGE_SMOKE,
                        player.getX() + (random.nextDouble() - 0.5) * width, player.getY() + random.nextDouble() * height,
                        player.getZ() + (random.nextDouble() - 0.5) * width,
                        (random.nextDouble() - 0.5) * 0.02, 0.005, (random.nextDouble() - 0.5) * 0.02);
            }
            if (random.nextInt(6) == 0) {
                mc.level.addParticle(ParticleTypes.SCULK_SOUL,
                        player.getX() + (random.nextDouble() - 0.5) * width, player.getY() + random.nextDouble() * height,
                        player.getZ() + (random.nextDouble() - 0.5) * width, 0, 0.02, 0);
            }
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
        if (cameraInRock(event)) {
            event.setNearPlaneDistance(0);
            event.setFarPlaneDistance(BURROW_FOG_FAR);
            event.setFogShape(FogShape.SPHERE);
            event.setCanceled(true);
            return;
        }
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
        if (cameraInRock(event)) {
            event.setRed(BURROW_R);
            event.setGreen(BURROW_G);
            event.setBlue(BURROW_B);
        } else if (cameraZone(event).isPresent()) {
            event.setRed(FOG_R);
            event.setGreen(FOG_G);
            event.setBlue(FOG_B);
        }
    }

    // ---- Deep Burrow: anti-x-ray fog, sculk vignette, echo hints ----

    /** Burrow fog colour #03080C and reach. */
    private static final float BURROW_R = 0x03 / 255f, BURROW_G = 0x08 / 255f, BURROW_B = 0x0C / 255f;
    private static final float BURROW_FOG_FAR = 1.8f;
    private static final ResourceLocation BURROW_VIGNETTE = IronsAddon.id("textures/misc/burrow_vignette.png");
    private static final int ECHO_RANGE = 4;
    private static boolean lavaNear;

    private static boolean localBurrowed(Minecraft mc) {
        return mc.player != null && ClientState.isBurrowed(mc.player.getId());
    }

    /** The local player is burrowed and the camera (eyes) sits inside passable rock. */
    private static boolean cameraInRock(ViewportEvent event) {
        Minecraft mc = Minecraft.getInstance();
        return mc.level != null && localBurrowed(mc) && Burrow.passable(mc.level.getBlockState(event.getCamera().getBlockPosition()));
    }

    /** No vanilla in-wall texture while burrowed: the vignette replaces it. */
    public static void onBlockScreenEffect(RenderBlockScreenEffectEvent event) {
        if (event.getOverlayType() == RenderBlockScreenEffectEvent.OverlayType.BLOCK && localBurrowed(Minecraft.getInstance())) {
            event.setCanceled(true);
        }
    }

    /** The sculk vignette (slowly breathing), tinted crimson in pulses when lava is within 2 blocks. */
    public static void onRenderGuiLayer(RenderGuiLayerEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (!event.getName().equals(VanillaGuiLayers.CAMERA_OVERLAYS) || mc.level == null || !localBurrowed(mc)) {
            return;
        }
        float time = (mc.level.getGameTime() + event.getPartialTick().getGameTimeDeltaPartialTick(false)) / 20f;
        float breath = 0.75f + 0.25f * Mth.sin(time * 2.2f);
        GuiGraphics graphics = event.getGuiGraphics();
        overlay(graphics, 1, 1, 1, breath);
        if (lavaNear) {
            float pulse = 0.5f + 0.5f * Mth.sin(time * 9f);
            overlay(graphics, 1, 0.15f + 0.6f * (1 - pulse), 0.2f + 0.7f * (1 - pulse), 0.35f + 0.5f * pulse);
        }
    }

    private static void overlay(GuiGraphics graphics, float r, float g, float b, float alpha) {
        int w = graphics.guiWidth();
        int h = graphics.guiHeight();
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.enableBlend();
        graphics.setColor(r, g, b, alpha);
        graphics.blit(BURROW_VIGNETTE, 0, 0, -90, 0, 0, w, h, w, h);
        graphics.setColor(1, 1, 1, 1);
        RenderSystem.disableBlend();
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
    }

    /** Every 10 ticks: faint cyan echoes on rock faces open to air within 4 blocks, and whether lava is within 2. */
    private static void burrowTick(Minecraft mc) {
        if (!localBurrowed(mc)) {
            lavaNear = false;
            return;
        }
        if (mc.player.tickCount % 10 != 0) {
            return;
        }
        Level level = mc.level;
        BlockPos eye = BlockPos.containing(mc.player.getEyePosition());
        RandomSource random = level.random;
        boolean lava = false;
        for (BlockPos pos : BlockPos.betweenClosed(eye.offset(-ECHO_RANGE, -ECHO_RANGE, -ECHO_RANGE), eye.offset(ECHO_RANGE, ECHO_RANGE, ECHO_RANGE))) {
            if (!lava && Math.abs(pos.getX() - eye.getX()) <= 2 && Math.abs(pos.getY() - eye.getY()) <= 2
                    && Math.abs(pos.getZ() - eye.getZ()) <= 2 && level.getFluidState(pos).is(FluidTags.LAVA)) {
                lava = true;
            }
            if (!Burrow.passable(level.getBlockState(pos)) || random.nextInt(3) != 0) {
                continue;
            }
            for (Direction side : Direction.values()) {
                BlockPos next = pos.relative(side);
                if (level.getBlockState(next).isAir()) {
                    Vec3 face = Vec3.atCenterOf(pos).add(side.getStepX() * 0.55, side.getStepY() * 0.55, side.getStepZ() * 0.55);
                    level.addParticle(ParticleTypes.SCULK_CHARGE_POP, face.x, face.y, face.z, 0, 0.01, 0);
                    break;
                }
            }
        }
        lavaNear = lava;
    }

    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        ClientState.clear();
    }
}
