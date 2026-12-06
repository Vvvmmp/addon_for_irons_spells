package dev.ironsaddon.client;

import dev.ironsaddon.IronsAddon;
import dev.ironsaddon.client.dissolve.TexturePixels;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;

@Mod(value = IronsAddon.MODID, dist = Dist.CLIENT)
public class IronsAddonClient {

    public IronsAddonClient(IEventBus modBus) {
        modBus.addListener((RegisterClientReloadListenersEvent event) ->
                event.registerReloadListener((ResourceManagerReloadListener) resourceManager -> TexturePixels.clear()));
        var gameBus = NeoForge.EVENT_BUS;
        gameBus.addListener(ClientRender::onRenderPlayer);
        gameBus.addListener(ClientRender::onRenderHand);
        gameBus.addListener(ClientRender::onRenderArm);
        gameBus.addListener(ClientRender::onClientTick);
        gameBus.addListener(ClientRender::onLoggingOut);
    }
}
