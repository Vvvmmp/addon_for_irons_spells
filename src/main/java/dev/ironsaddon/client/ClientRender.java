package dev.ironsaddon.client;

import dev.ironsaddon.client.dissolve.DissolveRenderer;
import dev.ironsaddon.siphon.UmbralSiphonEntity;
import com.mojang.blaze3d.shaders.FogShape;
import net.neoforged.neoforge.client.event.ViewportEvent;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.neoforged.neoforge.client.event.RenderArmEvent;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;

/** Client rendering: dissolved players as cubes (see {@link DissolveRenderer}), Siphon fog. Stasis cocoons: {@link CocoonRenderer}. */
public final class ClientRender {
    private static final double SPARK_RANGE_SQR = 64 * 64;
    private static final int SPARK_INTERVAL = 10;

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
        DissolveRenderer.clearTrails();
    }
}
