package dev.ironsaddon.siphon;

import dev.ironsaddon.registry.AddonEntities;
import dev.ironsaddon.spells.UmbralSiphonSpell;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.network.SyncManaPacket;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.Comparator;
import java.util.Optional;
import java.util.UUID;

/**
 * Umbral Siphon's zone: a stationary, invisible entity at the cast point. It pays the siphoned mana out over 3 s, makes
 * its inside count as dark, and hides players inside it from mobs' sight. The real light engine is never touched.
 */
public class UmbralSiphonEntity extends Entity {
    /** zoneAt's entity query reach: the largest radius. */
    public static final double QUERY_RANGE = 14;
    public static final int PAYOUT_TICKS = 60;
    public static final int SWEEP_INTERVAL = 10;
    /** A player who hurt the mob this recently is seen at any range: 4 s. */
    public static final int PROVOKED_TICKS = 80;
    public static final double VISIBILITY = 0.18;
    /** How far the aggro sweep looks for mobs targeting a hidden player. */
    public static final double SWEEP_RANGE = 48;
    private static final Vector3f HAZE = new Vector3f(0x0E / 255f, 0x3B / 255f, 0x3F / 255f);

    private static final EntityDataAccessor<Float> RADIUS = SynchedEntityData.defineId(UmbralSiphonEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Optional<UUID>> CASTER = SynchedEntityData.defineId(UmbralSiphonEntity.class, EntityDataSerializers.OPTIONAL_UUID);
    private static final EntityDataAccessor<Integer> LEVEL = SynchedEntityData.defineId(UmbralSiphonEntity.class, EntityDataSerializers.INT);

    private int lifeTicks;
    private float pendingMana;
    private int payoutTicks;
    @Nullable
    private UUID ownerUUID;

    public UmbralSiphonEntity(EntityType<? extends UmbralSiphonEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    public static UmbralSiphonEntity create(ServerLevel level, ServerPlayer caster, int spellLevel, float pendingMana) {
        UmbralSiphonEntity zone = new UmbralSiphonEntity(AddonEntities.UMBRAL_SIPHON.get(), level);
        zone.setPos(caster.position());
        zone.ownerUUID = caster.getUUID();
        zone.entityData.set(CASTER, Optional.of(caster.getUUID()));
        zone.entityData.set(LEVEL, spellLevel);
        zone.entityData.set(RADIUS, (float) UmbralSiphonSpell.radius(spellLevel));
        zone.lifeTicks = UmbralSiphonSpell.durationTicks(spellLevel);
        zone.pendingMana = pendingMana;
        zone.payoutTicks = PAYOUT_TICKS;
        return zone;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(RADIUS, 8f);
        builder.define(CASTER, Optional.empty());
        builder.define(LEVEL, 1);
    }

    public float radius() {
        return entityData.get(RADIUS);
    }

    public int spellLevel() {
        return entityData.get(LEVEL);
    }

    public Optional<UUID> casterId() {
        return entityData.get(CASTER);
    }

    /** Mana still to be paid out. */
    public float pendingMana() {
        return pendingMana;
    }

    public boolean contains(Vec3 pos) {
        double r = radius();
        return position().distanceToSqr(pos) <= r * r;
    }

    /** The nearest live zone containing {@code pos}, on either side. */
    public static Optional<UmbralSiphonEntity> zoneAt(Level level, Vec3 pos) {
        return level.getEntitiesOfClass(UmbralSiphonEntity.class, new AABB(pos, pos).inflate(QUERY_RANGE), z -> z.isAlive() && z.contains(pos))
                .stream().min(Comparator.comparingDouble(z -> z.position().distanceToSqr(pos)));
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) {
            clientParticles();
            return;
        }
        if (--lifeTicks <= 0) {
            discard();
            return;
        }
        payOut();
        if (tickCount % SWEEP_INTERVAL == 0) {
            dropAggro();
        }
    }

    /** An equal slice of the pending mana each tick for 3 s. An offline caster's slices are lost. */
    private void payOut() {
        if (payoutTicks <= 0) {
            return;
        }
        float slice = pendingMana / payoutTicks;
        pendingMana -= slice;
        payoutTicks--;
        if (slice > 0 && owner() instanceof ServerPlayer owner) {
            MagicData data = MagicData.getPlayerMagicData(owner);
            data.setMana(data.getMana() + slice);
            PacketDistributor.sendToPlayer(owner, new SyncManaPacket(data));
        }
    }

    /** The caster wherever they are on the server; the level lookup also finds players not on the player list. */
    @Nullable
    private Player owner() {
        if (ownerUUID == null || getServer() == null) {
            return null;
        }
        Player owner = getServer().getPlayerList().getPlayer(ownerUUID);
        return owner != null ? owner : level().getPlayerByUUID(ownerUUID);
    }

    /** Mobs drop their existing aggro on players this zone hides. */
    private void dropAggro() {
        double r = radius();
        for (Player player : level().getEntitiesOfClass(Player.class, getBoundingBox().inflate(r), this::containsEntity)) {
            for (Mob mob : level().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(SWEEP_RANGE), m -> hides(m, player))) {
                boolean brain = mob.getBrain().checkMemory(MemoryModuleType.ATTACK_TARGET, MemoryStatus.REGISTERED);
                if (brain && mob.getBrain().getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null) == player) {
                    mob.getBrain().eraseMemory(MemoryModuleType.ATTACK_TARGET);
                }
                if (mob.getTarget() == player) {
                    mob.setTarget(null);
                }
            }
        }
    }

    private boolean containsEntity(Entity entity) {
        return contains(entity.position());
    }

    /**
     * The Siphon rule of the shared target-change listener: refuse a player hidden by a zone. Both the original and
     * the current proposal are checked, so a redirect by another rule cannot launder it.
     */
    public static boolean refusesTarget(LivingChangeTargetEvent event) {
        LivingEntity looker = event.getEntity();
        return !looker.level().isClientSide
                && (hides(looker, event.getOriginalAboutToBeSetTarget()) || hides(looker, event.getNewAboutToBeSetTarget()));
    }

    /**
     * A player inside a zone is hidden from {@code looker} beyond the zone's notice range (doubled when glowing or
     * burning), unless they hurt it in the last 4 s. The Warden ignores zones.
     */
    public static boolean hides(LivingEntity looker, @Nullable LivingEntity target) {
        if (!(target instanceof Player player) || looker.getType() == EntityType.WARDEN) {
            return false;
        }
        Optional<UmbralSiphonEntity> zone = zoneAt(player.level(), player.position());
        if (zone.isEmpty()) {
            return false;
        }
        if (looker.getLastHurtByMob() == player && looker.tickCount - looker.getLastHurtByMobTimestamp() <= PROVOKED_TICKS) {
            return false;
        }
        boolean exposed = player.isCurrentlyGlowing() || player.hasEffect(MobEffects.GLOWING) || player.isOnFire();
        double range = UmbralSiphonSpell.noticeRange(zone.get().spellLevel()) * (exposed ? 2 : 1);
        return looker.distanceToSqr(player) > range * range;
    }

    /** A player inside a zone is seen x0.18 as well, except by the Warden. */
    public static void onVisibility(LivingEvent.LivingVisibilityEvent event) {
        if (event.getEntity() instanceof Player player && !player.level().isClientSide
                && !(event.getLookingEntity() != null && event.getLookingEntity().getType() == EntityType.WARDEN)
                && zoneAt(player.level(), player.position()).isPresent()) {
            event.modifyVisibility(VISIBILITY);
        }
    }

    /** A dark teal haze along the dome's ground edge; for the first 3 s, fading sparks streaming to the centre. */
    private void clientParticles() {
        RandomSource random = level().random;
        double r = radius();
        for (int i = 0; i < 3; i++) {
            double angle = random.nextDouble() * Math.PI * 2;
            level().addParticle(new DustParticleOptions(HAZE, 1.6f), getX() + Math.cos(angle) * r, getY() + random.nextDouble() * 0.6,
                    getZ() + Math.sin(angle) * r, 0, 0.01, 0);
        }
        if (tickCount < PAYOUT_TICKS) {
            for (int i = 0; i < 2; i++) {
                // From a random point on the upper half of the dome (the sky and nearby lights) towards the centre.
                double yaw = random.nextDouble() * Math.PI * 2;
                double pitch = random.nextDouble() * Math.PI / 2;
                Vec3 from = position().add(Math.cos(yaw) * Math.cos(pitch) * r, Math.sin(pitch) * r, Math.sin(yaw) * Math.cos(pitch) * r);
                Vec3 velocity = position().add(0, 1, 0).subtract(from).scale(0.06);
                level().addParticle(ParticleTypes.END_ROD, from.x, from.y, from.z, velocity.x, velocity.y, velocity.z);
            }
        }
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        lifeTicks = tag.getInt("LifeTicks");
        pendingMana = tag.getFloat("PendingMana");
        payoutTicks = tag.getInt("PayoutTicks");
        entityData.set(LEVEL, Math.max(1, tag.getInt("SpellLevel")));
        entityData.set(RADIUS, (float) UmbralSiphonSpell.radius(spellLevel()));
        if (tag.hasUUID("Owner")) {
            ownerUUID = tag.getUUID("Owner");
            entityData.set(CASTER, Optional.of(ownerUUID));
        }
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        tag.putInt("LifeTicks", lifeTicks);
        tag.putFloat("PendingMana", pendingMana);
        tag.putInt("PayoutTicks", payoutTicks);
        tag.putInt("SpellLevel", spellLevel());
        if (ownerUUID != null) {
            tag.putUUID("Owner", ownerUUID);
        }
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public boolean isNoGravity() {
        return true;
    }
}
