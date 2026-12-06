package dev.ironsaddon.spells;

import dev.ironsaddon.IronsAddon;
import io.redspace.ironsspellbooks.api.config.DefaultConfig;
import io.redspace.ironsspellbooks.api.registry.SchoolRegistry;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.CastType;
import io.redspace.ironsspellbooks.api.spells.SpellRarity;
import dev.ironsaddon.entity.HollowVesselEntity;
import dev.ironsaddon.registry.AddonAttachments;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

import java.util.Optional;

/** Hollow Vessel: leaves a hollow double of the caster that draws the enemies' wrath and bursts when destroyed. */
public class HollowVesselSpell extends AbstractSpell {
    private final ResourceLocation spellId = IronsAddon.id("hollow_vessel");

    private final DefaultConfig defaultConfig = new DefaultConfig()
            .setMinRarity(SpellRarity.LEGENDARY)
            .setSchoolResource(SchoolRegistry.ELDRITCH_RESOURCE)
            .setMaxLevel(3)
            .setCooldownSeconds(30)
            .build();

    public HollowVesselSpell() {
        this.baseManaCost = 60;
        this.manaCostPerLevel = 10;
        this.baseSpellPower = 12;
        this.spellPowerPerLevel = 4;
        this.castTime = 0;
    }

    @Override
    public ResourceLocation getSpellResource() {
        return spellId;
    }

    @Override
    public DefaultConfig getDefaultConfig() {
        return defaultConfig;
    }

    @Override
    public CastType getCastType() {
        return CastType.INSTANT;
    }

    /** Vessel health: 20 / 40 / 60. */
    public static float health(int level) {
        return 20 * level;
    }

    /** Vessel lifetime: 8 / 12 / 16 seconds. */
    public static int lifetimeTicks(int level) {
        return (4 + 4 * level) * 20;
    }

    @Override
    public void onCast(Level level, int spellLevel, LivingEntity entity, CastSource castSource, MagicData playerMagicData) {
        if (level instanceof ServerLevel serverLevel && entity instanceof Player player) {
            player.getData(AddonAttachments.VESSEL).map(serverLevel::getEntity).ifPresent(Entity::discard);
            HollowVesselEntity vessel = HollowVesselEntity.create(serverLevel, player, spellLevel, getSpellPower(spellLevel, player));
            player.setData(AddonAttachments.VESSEL, Optional.of(vessel.getUUID()));
        }
        super.onCast(level, spellLevel, entity, castSource, playerMagicData);
    }

    /** Learned in Iron's Eldritch research tree. */
    @Override
    public boolean requiresLearning() {
        return true;
    }

    @Override
    public boolean allowLooting() {
        return false;
    }
}
