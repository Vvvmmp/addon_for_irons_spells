package dev.ironsaddon;

import com.mojang.logging.LogUtils;
import dev.ironsaddon.burrow.Burrow;
import dev.ironsaddon.cocoon.Cocoon;
import dev.ironsaddon.deep.AmuletEffects;
import dev.ironsaddon.deep.DeepboundSet;
import dev.ironsaddon.deep.Dissolution;
import dev.ironsaddon.deep.EchoCatcher;
import dev.ironsaddon.discord.Madness;
import dev.ironsaddon.registry.AddonAttachments;
import dev.ironsaddon.registry.AddonEffects;
import dev.ironsaddon.registry.AddonEntities;
import dev.ironsaddon.network.AddonNetwork;
import dev.ironsaddon.registry.AddonItems;
import dev.ironsaddon.registry.AddonRecipes;
import dev.ironsaddon.registry.AddonSpells;
import dev.ironsaddon.ritual.RitualHandler;
import dev.ironsaddon.siphon.UmbralSiphonEntity;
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
        AddonSpells.SPELLS.register(modBus);
        AddonAttachments.ATTACHMENTS.register(modBus);
        AddonEffects.EFFECTS.register(modBus);
        AddonItems.ITEMS.register(modBus);
        AddonEntities.ENTITY_TYPES.register(modBus);
        modBus.addListener(AddonEntities::onAttributes);
        AddonRecipes.RECIPE_TYPES.register(modBus);
        AddonRecipes.RECIPE_SERIALIZERS.register(modBus);
        modBus.addListener(AddonItems::addToTabs);
        modBus.addListener(AddonNetwork::register);

        var gameBus = NeoForge.EVENT_BUS;
        gameBus.addListener(EventPriority.HIGHEST, EchoCatcher::onIncomingDamage);
        gameBus.addListener(EventPriority.HIGH, Dissolution::onIncomingDamage);
        gameBus.addListener(Dissolution::onPlayerTick);
        gameBus.addListener(Dissolution::onSpellCast);
        gameBus.addListener(Dissolution::onEffectAdded);
        gameBus.addListener(Dissolution::onStartTracking);
        gameBus.addListener(DeepboundSet::onPlayerTick);
        gameBus.addListener(AddonEntities::onChangeTarget);
        gameBus.addListener(AmuletEffects::onGameEvent);
        gameBus.addListener(AmuletEffects::onPlayerTick);
        gameBus.addListener(RitualHandler::onExperienceDrop);
        gameBus.addListener(RitualHandler::onRightClickBlock);
        // Last, so a listener that cancels the removal or expiry first keeps the mob frozen.
        gameBus.addListener(EventPriority.LOWEST, Cocoon::onEffectRemoved);
        gameBus.addListener(EventPriority.LOWEST, Cocoon::onEffectExpired);
        gameBus.addListener(Cocoon::onStartTracking);
        gameBus.addListener(Cocoon::onPlayerTick);
        gameBus.addListener(Cocoon::onDamagePost);
        gameBus.addListener(Cocoon::onLoggedOut);
        gameBus.addListener(Cocoon::onLoggedIn);
        gameBus.addListener(Cocoon::onRespawn);
        gameBus.addListener(Cocoon::onChangedDimension);
        // Last, so a listener that cancels the switch to spectator first keeps the cocoon.
        gameBus.addListener(EventPriority.LOWEST, Cocoon::onGameModeChange);
        gameBus.addListener(EventPriority.LOWEST, Madness::onEffectRemoved);
        gameBus.addListener(EventPriority.LOWEST, Madness::onEffectExpired);
        gameBus.addListener(Madness::onStartTracking);
        gameBus.addListener(Madness::onDamagePost);
        gameBus.addListener(Madness::onDeath);
        gameBus.addListener(UmbralSiphonEntity::onVisibility);
        gameBus.addListener(Burrow::onPlayerTick);
        gameBus.addListener(Burrow::onIncomingDamage);
        // After ISS's death handling, so a cocoon released by the death still finds the burrow entry.
        gameBus.addListener(EventPriority.LOWEST, Burrow::onDeath);
        gameBus.addListener(Burrow::onLoggedOut);
        gameBus.addListener(Burrow::onLoggedIn);
        gameBus.addListener(Burrow::onPreCast);
        gameBus.addListener(Burrow::onChangedDimension);
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MODID, path);
    }
}
