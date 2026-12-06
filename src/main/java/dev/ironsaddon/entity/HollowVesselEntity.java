package dev.ironsaddon.entity;

import dev.ironsaddon.deep.Allies;
import dev.ironsaddon.registry.AddonEntities;
import dev.ironsaddon.registry.AddonSpells;
import dev.ironsaddon.spells.HollowVesselSpell;
import io.redspace.ironsspellbooks.damage.DamageSources;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;
import java.util.UUID;

/** The caster's hollow double: draws hostile mobs, then bursts with Eldritch force. */
public class HollowVesselEntity extends PathfinderMob {
    public static final double AGGRO_RANGE = 16;
    public static final double EXPLOSION_RADIUS = 5;
    public static final int DARKNESS_TICKS = 60;
    private static final EntityDataAccessor<Optional<UUID>> OWNER = SynchedEntityData.defineId(HollowVesselEntity.class, EntityDataSerializers.OPTIONAL_UUID);

    private int lifetime = 20;
    private int hitsAbsorbed;
    private float explosionDamage;
    private boolean exploded;

    public HollowVesselEntity(EntityType<? extends HollowVesselEntity> type, Level level) {
        super(type, level);
        setNoAi(true);
        setPersistenceRequired();
    }

    public static AttributeSupplier.Builder createAttributes() {
        return PathfinderMob.createMobAttributes().add(Attributes.MAX_HEALTH, HollowVesselSpell.health(3)).add(Attributes.KNOCKBACK_RESISTANCE, 1);
    }

    public static HollowVesselEntity create(ServerLevel level, Player owner, int spellLevel, float explosionDamage) {
        HollowVesselEntity vessel = new HollowVesselEntity(AddonEntities.HOLLOW_VESSEL.get(), level);
        vessel.entityData.set(OWNER, Optional.of(owner.getUUID()));
        vessel.lifetime = HollowVesselSpell.lifetimeTicks(spellLevel);
        vessel.explosionDamage = explosionDamage;
        vessel.getAttribute(Attributes.MAX_HEALTH).setBaseValue(HollowVesselSpell.health(spellLevel));
        vessel.setHealth(vessel.getMaxHealth());
        vessel.moveTo(owner.getX(), owner.getY(), owner.getZ(), owner.getYRot(), owner.getXRot());
        vessel.setYHeadRot(owner.getYHeadRot());
        vessel.yBodyRot = owner.yBodyRot;
        level.addFreshEntity(vessel);
        return vessel;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(OWNER, Optional.empty());
    }

    @Nullable
    public UUID getOwnerId() {
        return entityData.get(OWNER).orElse(null);
    }

    /** The owner, if alive and in this dimension. */
    @Nullable
    public Player getOwner() {
        UUID id = getOwnerId();
        Player owner = id == null ? null : level().getPlayerByUUID(id);
        return owner != null && owner.isAlive() ? owner : null;
    }

    public int getHitsAbsorbed() {
        return hitsAbsorbed;
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) {
            return;
        }
        Player owner = getOwner();
        if (owner == null) {
            discard();
            return;
        }
        if (tickCount % 10 == 0) {
            for (Mob mob : level().getEntitiesOfClass(Mob.class, getBoundingBox().inflate(AGGRO_RANGE), m -> m instanceof Enemy && m.isAlive() && !Allies.sidesWith(m, owner))) {
                mob.setTarget(this);
            }
        }
        if (tickCount >= lifetime) {
            explode();
        }
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        boolean hurt = super.hurt(source, amount);
        if (hurt && !level().isClientSide) {
            hitsAbsorbed++;
        }
        return hurt;
    }

    @Override
    public void die(DamageSource source) {
        if (!level().isClientSide) {
            explode();
        }
    }

    /** Eldritch burst: the more blows it took, the harder it hits (×0.5 untouched, up to ×1.5). */
    public void explode() {
        if (exploded || !(level() instanceof ServerLevel level)) {
            return;
        }
        exploded = true;
        Player owner = getOwner();
        if (owner != null) {
            float damage = explosionDamage * Math.min(1.5f, 0.5f + 0.1f * hitsAbsorbed);
            DamageSource source = AddonSpells.HOLLOW_VESSEL.get().getDamageSource(this, owner);
            for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(EXPLOSION_RADIUS),
                    e -> e != this && e != owner && !e.isAlliedTo(owner) && !owner.isAlliedTo(e) && e.distanceTo(this) <= EXPLOSION_RADIUS)) {
                DamageSources.applyDamage(target, damage, source);
                target.addEffect(new MobEffectInstance(MobEffects.DARKNESS, DARKNESS_TICKS), this);
            }
        }
        level.sendParticles(ParticleTypes.SONIC_BOOM, getX(), getY(0.5), getZ(), 1, 0, 0, 0, 0);
        level.sendParticles(ParticleTypes.SCULK_SOUL, getX(), getY(0.5), getZ(), 24, 1.5, 1, 1.5, 0.05);
        level.playSound(null, getX(), getY(), getZ(), SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 0.6f, 1);
        discard();
    }

    @Override
    public boolean causeFallDamage(float distance, float multiplier, DamageSource source) {
        return false;
    }

    @Override
    public boolean canDrownInFluidType(net.neoforged.neoforge.fluids.FluidType type) {
        return false;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public boolean removeWhenFarAway(double distance) {
        return false;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        UUID owner = getOwnerId();
        if (owner != null) {
            tag.putUUID("Owner", owner);
        }
        tag.putInt("Lifetime", lifetime);
        tag.putInt("Hits", hitsAbsorbed);
        tag.putFloat("ExplosionDamage", explosionDamage);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        entityData.set(OWNER, tag.hasUUID("Owner") ? Optional.of(tag.getUUID("Owner")) : Optional.empty());
        lifetime = tag.getInt("Lifetime");
        hitsAbsorbed = tag.getInt("Hits");
        explosionDamage = tag.getFloat("ExplosionDamage");
    }
}
