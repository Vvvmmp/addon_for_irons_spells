package dev.ironsaddon.registry;

import dev.ironsaddon.IronsAddon;
import dev.ironsaddon.deep.Dissolution;
import dev.ironsaddon.discord.Madness;
import dev.ironsaddon.entity.HollowVesselEntity;
import dev.ironsaddon.siphon.UmbralSiphonEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.UUID;

public final class AddonEntities {
    public static final DeferredRegister<EntityType<?>> ENTITY_TYPES = DeferredRegister.create(Registries.ENTITY_TYPE, IronsAddon.MODID);

    public static final DeferredHolder<EntityType<?>, EntityType<HollowVesselEntity>> HOLLOW_VESSEL = ENTITY_TYPES.register("hollow_vessel",
            () -> EntityType.Builder.<HollowVesselEntity>of(HollowVesselEntity::new, MobCategory.MISC).sized(0.6f, 1.8f).clientTrackingRange(10).build("hollow_vessel"));
    public static final DeferredHolder<EntityType<?>, EntityType<UmbralSiphonEntity>> UMBRAL_SIPHON = ENTITY_TYPES.register("umbral_siphon",
            () -> EntityType.Builder.<UmbralSiphonEntity>of(UmbralSiphonEntity::new, MobCategory.MISC).sized(0.5f, 0.5f)
                    .clientTrackingRange(6).updateInterval(Integer.MAX_VALUE).noSummon().fireImmune().build("umbral_siphon"));

    private AddonEntities() {
    }

    public static void onAttributes(EntityAttributeCreationEvent event) {
        event.put(HOLLOW_VESSEL.get(), HollowVesselEntity.createAttributes().build());
    }

    /**
     * The shared target-change listener. Each rule may only cancel or redirect, and must give the same result in any
     * order (a cancel ends the event; a refusing rule checks the original proposal too, so a redirect cannot launder it).
     * <ul>
     * <li>Madness: a mad mob never targets a player or the caster's allies.</li>
     * <li>Umbral Siphon: a player inside a zone is unseen beyond the zone's notice range (the Warden ignores it).</li>
     * <li>Dissolution: a mob does not pick a dissolved player (or a revealed one it was not hit by) as a target; the
     * Warden and bosses ignore this.</li>
     * <li>Hollow Vessel: a mob turning on a player who has a vessel nearby turns on the vessel instead.</li>
     * </ul>
     */
    public static void onChangeTarget(LivingChangeTargetEvent event) {
        if (Madness.refusesTarget(event) || UmbralSiphonEntity.refusesTarget(event)
                || Dissolution.refusesTarget(event)) {
            event.setCanceled(true);
            return;
        }
        if (!(event.getNewAboutToBeSetTarget() instanceof Player player) || player.level().isClientSide) {
            return;
        }
        UUID vesselId = player.getData(AddonAttachments.VESSEL).orElse(null);
        if (vesselId != null && player.level() instanceof net.minecraft.server.level.ServerLevel level
                && level.getEntity(vesselId) instanceof HollowVesselEntity vessel && vessel.isAlive()
                && vessel.distanceTo(event.getEntity()) <= HollowVesselEntity.AGGRO_RANGE) {
            event.setNewAboutToBeSetTarget(vessel);
        }
    }
}
