package dev.ironsaddon.spells;

import dev.ironsaddon.IronsAddon;
import dev.ironsaddon.discord.Madness;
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
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

import java.util.List;

/** Abyssal Discord: a wave around the caster drives every nearby mob mad, so the crowd turns on itself. */
public class AbyssalDiscordSpell extends AbstractSpell {
    /** Darkness for other players caught in the wave: 3 s. */
    public static final int PLAYER_DARKNESS_TICKS = 60;

    private final ResourceLocation spellId = IronsAddon.id("abyssal_discord");

    private final DefaultConfig defaultConfig = new DefaultConfig()
            .setMinRarity(SpellRarity.EPIC)
            .setSchoolResource(SchoolRegistry.ELDRITCH_RESOURCE)
            .setMaxLevel(3)
            .setCooldownSeconds(30)
            .build();

    public AbyssalDiscordSpell() {
        this.baseManaCost = 70;
        this.manaCostPerLevel = 10;
        this.baseSpellPower = 1;
        this.spellPowerPerLevel = 1;
        this.castTime = 0;
    }

    /** Wave radius: 8 / 10 / 12 blocks. */
    public static double radius(int level) {
        return 6 + 2 * level;
    }

    /** Madness length: 8 / 11 / 14 s. */
    public static int durationTicks(int level) {
        return (5 + 3 * level) * 20;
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

    @Override
    public void onCast(Level level, int spellLevel, LivingEntity entity, CastSource castSource, MagicData playerMagicData) {
        if (level instanceof ServerLevel serverLevel && entity instanceof ServerPlayer caster) {
            double r = radius(spellLevel);
            for (LivingEntity living : serverLevel.getEntitiesOfClass(LivingEntity.class, caster.getBoundingBox().inflate(r),
                    e -> e != caster && e.isAlive() && e.distanceToSqr(caster) <= r * r)) {
                if (living instanceof Player other) {
                    if (!other.isAlliedTo(caster) && !other.isSpectator()) {
                        other.addEffect(new MobEffectInstance(MobEffects.DARKNESS, PLAYER_DARKNESS_TICKS, 0), caster);
                    }
                } else if (living instanceof Mob mob) {
                    Madness.apply(mob, caster, spellLevel, 0, durationTicks(spellLevel));
                }
            }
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
