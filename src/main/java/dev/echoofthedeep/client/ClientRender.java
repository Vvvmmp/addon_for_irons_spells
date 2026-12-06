package dev.echoofthedeep.client;

import dev.echoofthedeep.client.dissolve.DissolveRenderer;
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

/** Client rendering: dissolved players as cubes (see {@link DissolveRenderer}). */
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

    /** A hand holding an item is drawn as cubes, arm and item together; an empty arm goes through {@link #onRenderArm}. */
    public static void onRenderHand(RenderHandEvent event) {
        AbstractClientPlayer player = Minecraft.getInstance().player;
        if (player == null || event.getItemStack().isEmpty() || DissolveRenderer.isCapturing()) {
            return;
        }
        float scatter = DissolveRenderer.scatter(player, event.getPartialTick());
        if (scatter >= 0) {
            event.setCanceled(true);
            DissolveRenderer.renderHandWithItem(player, event.getHand(), event.getItemStack(), event.getInterpolatedPitch(),
                    event.getSwingProgress(), event.getEquipProgress(), event.getPoseStack(), event.getMultiBufferSource(),
                    event.getPackedLight(), event.getPartialTick(), scatter);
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

    /** Now and then a soul rises out of a dissolved player's cubes: about one per {@link #SPARK_INTERVAL} ticks. */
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
            // The body's bounding box, so the souls follow crouching and swimming.
            double width = player.getBbWidth();
            mc.level.addParticle(ParticleTypes.SOUL,
                    player.getX() + (random.nextDouble() - 0.5) * width, player.getY() + random.nextDouble() * player.getBbHeight(),
                    player.getZ() + (random.nextDouble() - 0.5) * width, 0, 0.03, 0);
        }
    }

    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        ClientState.clear();
        DissolveRenderer.clearTrails();
    }
}
