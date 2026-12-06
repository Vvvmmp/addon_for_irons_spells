package dev.ironsaddon;

import com.mojang.logging.LogUtils;
import dev.ironsaddon.deep.Dissolution;
import dev.ironsaddon.deep.LegacyCleanup;
import dev.ironsaddon.network.AddonNetwork;
import dev.ironsaddon.registry.AddonAttachments;
import dev.ironsaddon.registry.AddonItems;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;

@Mod(IronsAddon.MODID)
public class IronsAddon {
    public static final String MODID = "irons_addon";
    public static final Logger LOGGER = LogUtils.getLogger();

    public IronsAddon(IEventBus modBus) {
        AddonAttachments.ATTACHMENTS.register(modBus);
        AddonItems.ITEMS.register(modBus);
        modBus.addListener(AddonItems::addToTabs);
        modBus.addListener(AddonNetwork::register);

        var gameBus = NeoForge.EVENT_BUS;
        gameBus.addListener(EventPriority.HIGH, Dissolution::onIncomingDamage);
        gameBus.addListener(Dissolution::onPlayerTick);
        gameBus.addListener(Dissolution::onSpellCast);
        gameBus.addListener(Dissolution::onEffectAdded);
        gameBus.addListener(Dissolution::onStartTracking);
        gameBus.addListener(Dissolution::onChangeTarget);
        gameBus.addListener(Dissolution::onLoggedIn);
        gameBus.addListener(Dissolution::onRespawn);
        gameBus.addListener(Dissolution::onChangedDimension);
        gameBus.addListener(LegacyCleanup::onLoggedIn);
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MODID, path);
    }
}
