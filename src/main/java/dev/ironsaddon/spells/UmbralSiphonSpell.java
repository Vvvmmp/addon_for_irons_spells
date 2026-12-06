package dev.ironsaddon.spells;

import dev.ironsaddon.IronsAddon;
import dev.ironsaddon.siphon.SiphonMath;
import dev.ironsaddon.siphon.UmbralSiphonEntity;
import io.redspace.ironsspellbooks.api.config.DefaultConfig;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.registry.SchoolRegistry;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import io.redspace.ironsspellbooks.api.spells.CastType;
import io.redspace.ironsspellbooks.api.spells.SpellRarity;
import io.redspace.ironsspellbooks.api.util.Utils;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** Umbral Siphon: eats the light around the caster for mana and leaves a zone of imitated darkness. */
public class UmbralSiphonSpell extends AbstractSpell {
    private final ResourceLocation spellId = IronsAddon.id("umbral_siphon");

    private final DefaultConfig defaultConfig = new DefaultConfig()
            .setMinRarity(SpellRarity.RARE)
            .setSchoolResource(SchoolRegistry.ELDRITCH_RESOURCE)
            .setMaxLevel(3)
            .setCooldownSeconds(35)
            .build();

    public UmbralSiphonSpell() {
        this.baseManaCost = 100;
        this.manaCostPerLevel = 0;
        this.baseSpellPower = 1;
        this.spellPowerPerLevel = 1;
        this.castTime = 0;
    }

    /** Zone radius: 8 / 11 / 14 blocks. */
    public static double radius(int level) {
        return 5 + 3 * level;
    }

    /** Zone length: 10 / 14 / 18 s. */
    public static int durationTicks(int level) {
        return (6 + 4 * level) * 20;
    }

    /** How close a mob must be to notice a player in the zone: 4.5 / 4.0 / 3.5 blocks. */
    public static double noticeRange(int level) {
        return 5 - 0.5 * level;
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

    @Override
    public List<MutableComponent> getUniqueInfo(int spellLevel, LivingEntity caster) {
        return List.of(
                Component.translatable("ui.irons_spellbooks.radius", Utils.stringTruncation(radius(spellLevel), 1)),
                Component.translatable("ui.irons_spellbooks.effect_length", Utils.timeFromTicks(durationTicks(spellLevel), 1)));
    }

    /** Samples the light once, scorches the spot for 20 s, and leaves the zone at the caster's feet to pay out. */
    @Override
    public void onCast(Level level, int spellLevel, LivingEntity entity, CastSource castSource, MagicData playerMagicData) {
        if (level instanceof ServerLevel serverLevel && entity instanceof ServerPlayer caster) {
            Vec3 centre = caster.position();
            double r = radius(spellLevel);
            float gain = 0;
            if (!SiphonMath.scorched(serverLevel, centre)) {
                SiphonMath.Sample sample = SiphonMath.sample(serverLevel, centre, r);
                gain = (float) SiphonMath.manaGain(sample.avgLight(), sample.sources());
            }
            SiphonMath.markScorched(serverLevel, centre, r);
            serverLevel.addFreshEntity(UmbralSiphonEntity.create(serverLevel, caster, spellLevel, gain));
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
