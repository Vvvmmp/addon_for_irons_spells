package dev.ironsaddon.client;

import dev.ironsaddon.IronsAddon;
import dev.ironsaddon.client.dissolve.TexturePixels;
import dev.ironsaddon.registry.AddonEffects;
import dev.ironsaddon.registry.AddonEntities;
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.world.effect.MobEffectInstance;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.extensions.common.IClientMobEffectExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;

@Mod(value = IronsAddon.MODID, dist = Dist.CLIENT)
public class IronsAddonClient {

    public IronsAddonClient(IEventBus modBus) {
        modBus.addListener((EntityRenderersEvent.RegisterRenderers event) ->
                event.registerEntityRenderer(AddonEntities.HOLLOW_VESSEL.get(), HollowVesselRenderer::new));
        modBus.addListener((EntityRenderersEvent.RegisterRenderers event) ->
                event.registerEntityRenderer(AddonEntities.UMBRAL_SIPHON.get(), NoopRenderer::new));
        modBus.addListener((RegisterClientExtensionsEvent event) -> event.registerMobEffect(new IClientMobEffectExtensions() {
            @Override
            public boolean isVisibleInInventory(MobEffectInstance instance) {
                return false;
            }

            @Override
            public boolean isVisibleInGui(MobEffectInstance instance) {
                return false;
            }
        }, AddonEffects.STASIS.get()));
        modBus.addListener((RegisterClientReloadListenersEvent event) ->
                event.registerReloadListener((ResourceManagerReloadListener) resourceManager -> TexturePixels.clear()));
        var gameBus = NeoForge.EVENT_BUS;
        gameBus.addListener(ClientRender::onRenderPlayer);
        gameBus.addListener(ClientRender::onRenderHand);
        gameBus.addListener(ClientRender::onRenderArm);
        gameBus.addListener(ClientRender::onClientTick);
        gameBus.addListener(CocoonRenderer::onRenderLiving);
        gameBus.addListener(CocoonRenderer::onRenderLevel);
        gameBus.addListener(CocoonRenderer::onClientTick);
        gameBus.addListener(CocoonRenderer::onLoggingOut);
        gameBus.addListener(ClientRender::onLoggingOut);
        gameBus.addListener(ClientRender::onRenderFog);
        gameBus.addListener(ClientRender::onFogColor);
    }
}
