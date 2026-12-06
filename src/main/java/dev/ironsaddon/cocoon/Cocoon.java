package dev.ironsaddon.cocoon;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.ironsaddon.IronsAddon;
import dev.ironsaddon.burrow.Burrow;
import dev.ironsaddon.deep.Allies;
import dev.ironsaddon.mixin.CreeperAccessor;
import dev.ironsaddon.registry.AddonAttachments;
import dev.ironsaddon.registry.AddonEffects;
import dev.ironsaddon.deep.Dissolution;
import dev.ironsaddon.registry.AddonSpells;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import io.redspace.ironsspellbooks.capabilities.magic.PlayerRecasts;
import io.redspace.ironsspellbooks.capabilities.magic.RecastInstance;
import io.redspace.ironsspellbooks.capabilities.magic.RecastResult;
import io.redspace.ironsspellbooks.config.ServerConfigs;
import io.redspace.ironsspellbooks.entity.mobs.IMagicSummon;
import io.redspace.ironsspellbooks.network.SyncManaPacket;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import javax.annotation.Nullable;
import io.redspace.ironsspellbooks.api.util.Utils;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.protocol.game.ClientboundRemoveMobEffectPacket;
import net.minecraft.network.protocol.game.ClientboundUpdateMobEffectPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import java.util.Optional;

/** Stasis Cocoon: which mob is aimed at, what the cocoon does to it, and the Stasis freeze. */
public final class Cocoon {
    /** Mobs carried even though they are hostile (shulker by default). */
    public static final TagKey<EntityType<?>> CARRY_TAG = TagKey.create(Registries.ENTITY_TYPE, IronsAddon.id("cocoon_carry"));

    public enum Mode { STASIS, CARRY }

    /** Why a carried mob is let out. */
    public enum Reason { RECAST, TIMEOUT, NO_MANA, BIG_HIT, DEATH, LOGOUT, COUNTERSPELL, SPECTATOR, VOID }

    /** How far {@link #safeSpot} looks for room. */
    private static final int SAFE_RADIUS = 5;
    /** How far the recast aims. */
    private static final double RELEASE_RANGE = 4;
    /** The cocoon hangs this far behind the caster; "next to the player" releases put the mob there. */
    public static final double BEHIND = 1.1;

    /** What a mob had before Stasis. */
    public record StasisPrev(boolean noAi, boolean noGravity, boolean invulnerable) {
        public static final Codec<StasisPrev> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.BOOL.fieldOf("no_ai").forGetter(StasisPrev::noAi),
                Codec.BOOL.fieldOf("no_gravity").forGetter(StasisPrev::noGravity),
                Codec.BOOL.fieldOf("invulnerable").forGetter(StasisPrev::invulnerable)
        ).apply(i, StasisPrev::new));
    }

    /** Holds the mob still every tick and keeps a creeper's fuse at zero. */
    public static final class StasisEffect extends MobEffect {
        public StasisEffect() {
            super(MobEffectCategory.NEUTRAL, 0x0F4F5A);
        }

        @Override
        public boolean shouldApplyEffectTickThisTick(int duration, int amplifier) {
            return true;
        }

        @Override
        public boolean applyEffectTick(LivingEntity entity, int amplifier) {
            holdStill(entity);
            return true;
        }
    }

    private Cocoon() {
    }

    /** The mob in the player's crosshair, blocks in between stopping the ray. */
    public static Optional<Mob> target(Player player, double range) {
        return Utils.raycastForEntity(player.level(), player, (float) range, true) instanceof EntityHitResult hit
                && hit.getEntity() instanceof Mob mob ? Optional.of(mob) : Optional.empty();
    }

    /** Empty = refused: bosses, another player's pets and summons, and mobs too heavy to carry. */
    public static Optional<Mode> mode(Mob mob, Player caster, int level) {
        if (Allies.isBoss(mob) || Allies.isOwnedByOther(mob, caster)) {
            return Optional.empty();
        }
        if (mob instanceof Enemy && !mob.getType().is(CARRY_TAG) && !caster.isCrouching()) {
            return Optional.of(Mode.STASIS);
        }
        // Carry discards the mob, so no summon is ever carried, not even the caster's own.
        return !(mob instanceof IMagicSummon) && mob.getMaxHealth() <= carryMaxHealth(level) ? Optional.of(Mode.CARRY) : Optional.empty();
    }

    /** Heaviest carriable mob: 40 / 80 / 140 max health. */
    public static float carryMaxHealth(int level) {
        return switch (level) {
            case 1 -> 40;
            case 2 -> 80;
            default -> 140;
        };
    }

    /** Stasis length: 6 / 8 / 10 seconds. */
    public static int stasisTicks(int level) {
        return (4 + 2 * level) * 20;
    }

    /** Freezes the mob: no AI, gravity or movement, invulnerable, fuse reset. Its old state is kept to restore. */
    public static void applyStasis(Mob mob, int level) {
        // A frozen state is saved only once there is an effect whose end will restore it; denied -> untouched.
        boolean wasFrozen = mob.hasData(AddonAttachments.STASIS_PREV);
        StasisPrev prev = new StasisPrev(mob.isNoAi(), mob.isNoGravity(), mob.isInvulnerable());
        MobEffectInstance stasis = new MobEffectInstance(AddonEffects.STASIS, stasisTicks(level), 0, false, false, false);
        if (!mob.addEffect(stasis)) {
            return;
        }
        if (!wasFrozen) { // a second cocoon must not save the frozen state
            mob.setData(AddonAttachments.STASIS_PREV, prev);
        }
        mob.setNoAi(true);
        mob.setNoGravity(true);
        mob.setInvulnerable(true);
        holdStill(mob);
        if (mob.level() instanceof ServerLevel level0) {
            // Vanilla does not send a mob's effects to watchers; the cocoon render needs it.
            level0.getChunkSource().broadcast(mob, new ClientboundUpdateMobEffectPacket(mob.getId(), stasis, false));
        }
    }

    static void holdStill(LivingEntity entity) {
        entity.setDeltaMovement(Vec3.ZERO);
        if (entity instanceof Creeper creeper) {
            CreeperAccessor fuse = (CreeperAccessor) creeper;
            creeper.setSwellDir(-1);
            fuse.irons_addon$setSwell(0);
            fuse.irons_addon$setOldSwell(0);
        }
    }

    private static void restore(LivingEntity entity) {
        if (entity instanceof Mob mob && mob.level() instanceof ServerLevel level && mob.hasData(AddonAttachments.STASIS_PREV)) {
            StasisPrev prev = mob.removeData(AddonAttachments.STASIS_PREV);
            mob.setNoAi(prev.noAi());
            mob.setNoGravity(prev.noGravity());
            mob.setInvulnerable(prev.invulnerable());
            level.getChunkSource().broadcast(mob, new ClientboundRemoveMobEffectPacket(mob.getId(), AddonEffects.STASIS));
        }
    }

    public static void onEffectRemoved(MobEffectEvent.Remove event) {
        if (event.getEffect().is(AddonEffects.STASIS)) {
            restore(event.getEntity());
        }
    }

    public static void onEffectExpired(MobEffectEvent.Expired event) {
        if (event.getEffectInstance() != null && event.getEffectInstance().is(AddonEffects.STASIS)) {
            restore(event.getEntity());
        }
    }

    /** A player who starts watching a frozen mob learns about its cocoon. */
    public static void onStartTracking(PlayerEvent.StartTracking event) {
        if (event.getTarget() instanceof Mob mob && event.getEntity() instanceof ServerPlayer tracker) {
            MobEffectInstance stasis = mob.getEffect(AddonEffects.STASIS);
            if (stasis != null) {
                tracker.connection.send(new ClientboundUpdateMobEffectPacket(mob.getId(), stasis, false));
            }
        }
    }
    // ---- Carry: the mob lives as data on the ISS recast ----

    private static String spellId() {
        return AddonSpells.STASIS_COCOON.get().getSpellId();
    }

    /** Carry time: 60 / 90 / 120 s, times the eldritch spell power, at most 180 s. */
    public static int carryTicks(int level, float power) {
        return (int) Math.min(180 * 20, (30 + 30 * level) * 20 * power);
    }

    /** Mana per second while carrying: 6 / 5 / 4. */
    public static int upkeep(int level) {
        return 7 - level;
    }

    /** Server side: whether the player carries a cocoon (an active Stasis Cocoon recast). */
    public static boolean isCarrying(Player player) {
        return MagicData.getPlayerMagicData(player).getPlayerRecasts().hasRecastForSpell(spellId());
    }

    /**
     * The first cast of a carry: riders, vehicle and leash are dropped, the mob is saved and discarded (no loot), and
     * its data goes onto a new recast. A mob that cannot be saved is left alone.
     */
    public static boolean pickUp(ServerPlayer player, Mob mob, int level, CastSource source, MagicData magic) {
        AbstractSpell spell = AddonSpells.STASIS_COCOON.get();
        if (magic.getPlayerRecasts().hasRecastForSpell(spell)) {
            return false;
        }
        mob.ejectPassengers();
        mob.stopRiding();
        if (mob.isLeashed()) {
            mob.dropLeash(true, true);
        }
        CompoundTag tag = new CompoundTag();
        if (!mob.save(tag)) {
            return false;
        }
        Vec3 from = mob.position();
        mob.discard();
        CocoonCastData data = new CocoonCastData(tag);
        int ticks = carryTicks(level, (float) spell.getSchoolType().getPowerFor(player));
        if (!magic.getPlayerRecasts().addRecast(new RecastInstance(spell.getSpellId(), level, spell.getRecastCount(level, player), ticks, source, data), magic)) {
            releaseCocoon(player, data, Reason.RECAST, from); // never lose the mob
            return false;
        }
        player.serverLevel().sendParticles(ParticleTypes.SCULK_SOUL, from.x, from.y + mob.getBbHeight() / 2, from.z, 12,
                mob.getBbWidth() / 2, mob.getBbHeight() / 2, mob.getBbWidth() / 2, 0.02);
        Dissolution.broadcastState(player);
        return true;
    }

    /** The recast: remembers where the player aims, up to 4 blocks ahead, stopped by blocks. ISS then ends the recast. */
    public static void aimRecast(ServerPlayer player, CocoonCastData data) {
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle();
        BlockHitResult hit = player.level().clip(new ClipContext(eye, eye.add(look.scale(RELEASE_RANGE)),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        data.releaseAt = hit.getLocation().subtract(look.scale(0.5));
    }

    /** Where ISS's recast result sends the mob. */
    public static Reason reason(RecastResult result, ServerPlayer player) {
        return switch (result) {
            case USED_ALL_RECASTS -> Reason.RECAST;
            case COUNTERSPELL -> Reason.COUNTERSPELL;
            case DEATH -> player.getY() < player.level().getMinBuildHeight() ? Reason.VOID : Reason.DEATH;
            case USER_CANCEL -> Reason.NO_MANA;
            case TIMEOUT, COMMAND -> Reason.TIMEOUT;
        };
    }

    /**
     * The one way a carried mob comes back. The data is cleared before the mob is spawned, so a second call does
     * nothing. {@code at}: where the mob should appear (the recast's aim); null = by {@code reason}, around the player.
     */
    public static Optional<Entity> releaseCocoon(ServerPlayer player, CocoonCastData data, Reason reason, @Nullable Vec3 at) {
        CompoundTag tag = data.mob;
        if (tag == null) {
            return Optional.empty();
        }
        data.mob = null;
        ServerLevel level = player.serverLevel();
        Optional<Entity> created = EntityType.create(tag, level);
        if (created.isEmpty()) {
            IronsAddon.LOGGER.error("Stasis Cocoon could not recreate the carried mob {}", tag.getString("id"));
            return Optional.empty();
        }
        Entity entity = created.get();
        // In the void the player's position is no place for the mob: use the last ground the player stood on.
        Vec3 origin = player.position();
        if (origin.y < level.getMinBuildHeight()) {
            origin = player.getData(AddonAttachments.LAST_SAFE_POS).orElseGet(() -> Vec3.atBottomCenterOf(level.getSharedSpawnPos()));
        }
        Vec3 preferred;
        if (at != null) {
            preferred = at.subtract(0, entity.getBbHeight() / 2, 0); // the mob's middle at the aimed point
        } else if (reason == Reason.DEATH || reason == Reason.LOGOUT || reason == Reason.VOID) {
            preferred = origin;
        } else {
            preferred = origin.subtract(Vec3.directionFromRotation(0, player.getYRot()).scale(BEHIND));
        }
        Vec3 spot = safeSpot(level, entity, preferred, Burrow.entry(player).orElse(null), origin);
        entity.moveTo(spot.x, spot.y, spot.z, entity.getYRot(), entity.getXRot());
        entity.setDeltaMovement(Vec3.ZERO);
        entity.resetFallDistance();
        // data.mob is already cleared, so the mob is never released twice; never make a second copy of it.
        if (level.getEntity(entity.getUUID()) != null) {
            IronsAddon.LOGGER.warn("Stasis Cocoon did not release {} at {}: an entity with UUID {} already exists",
                    tag.getString("id"), spot, entity.getUUID());
            return Optional.empty();
        }
        if (!level.addFreshEntity(entity)) {
            IronsAddon.LOGGER.warn("Stasis Cocoon could not release {} at {}: the level refused it", tag.getString("id"), spot);
            return Optional.empty();
        }
        if (entity instanceof LivingEntity living) {
            living.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 40, 0, false, false)); // 2 s, no fall damage
            if (reason == Reason.BIG_HIT) {
                living.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 40, 1));
            }
        }
        double h = entity.getBbHeight();
        double w = entity.getBbWidth() / 2;
        switch (reason) {
            case TIMEOUT -> level.sendParticles(ParticleTypes.SCULK_SOUL, spot.x, spot.y + h / 2, spot.z, 16, w, h / 2, w, 0.02);
            case NO_MANA -> level.playSound(null, spot.x, spot.y, spot.z, SoundEvents.BONE_BLOCK_BREAK, SoundSource.PLAYERS, 1, 0.7f);
            default -> level.sendParticles(ParticleTypes.SCULK_SOUL, spot.x, spot.y + h / 2, spot.z, 6, w, h / 2, w, 0.02);
        }
        return Optional.of(entity);
    }

    /**
     * Where {@code mob} can appear near {@code preferred}: {@code preferred} itself, else the nearest block position within
     * 5 blocks where its bounding box hits nothing solid, else {@code burrowEntry} (Deep Burrow's entry point, when
     * released underground; null if none), else {@code playerPos}.
     */
    public static Vec3 safeSpot(ServerLevel level, Entity mob, Vec3 preferred, @Nullable Vec3 burrowEntry, Vec3 playerPos) {
        if (fits(level, mob, preferred)) {
            return preferred;
        }
        BlockPos origin = BlockPos.containing(preferred);
        Vec3 best = null;
        double bestDist = SAFE_RADIUS * SAFE_RADIUS;
        for (int dx = -SAFE_RADIUS; dx <= SAFE_RADIUS; dx++) {
            for (int dy = -SAFE_RADIUS; dy <= SAFE_RADIUS; dy++) {
                for (int dz = -SAFE_RADIUS; dz <= SAFE_RADIUS; dz++) {
                    Vec3 spot = new Vec3(origin.getX() + dx + 0.5, origin.getY() + dy, origin.getZ() + dz + 0.5);
                    double dist = spot.distanceToSqr(preferred);
                    if (dist <= bestDist && fits(level, mob, spot)) {
                        best = spot;
                        bestDist = dist;
                    }
                }
            }
        }
        if (best != null) {
            return best;
        }
        return burrowEntry != null ? burrowEntry : playerPos;
    }

    private static boolean fits(ServerLevel level, Entity mob, Vec3 feet) {
        AABB box = mob.getDimensions(mob.getPose()).makeBoundingBox(feet);
        return feet.y >= level.getMinBuildHeight() && level.getWorldBorder().isWithinBounds(box) && level.noCollision(mob, box);
    }

    /**
     * Our own release triggers: the mob comes out first, then the recast ends (USER_CANCEL), so
     * {@code onRecastFinished} finds empty data and only starts the cooldown.
     */
    private static void drop(ServerPlayer player, Reason reason) {
        PlayerRecasts recasts = MagicData.getPlayerMagicData(player).getPlayerRecasts();
        RecastInstance instance = recasts.getRecastInstance(spellId());
        if (instance != null && instance.getCastData() instanceof CocoonCastData data) {
            releaseCocoon(player, data, reason, null);
            recasts.removeRecast(instance, RecastResult.USER_CANCEL);
        }
    }

    /** Upkeep each second, and the last ground the player stood on. */
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.tickCount % 20 != 0) {
            return;
        }
        if (player.onGround()) {
            player.setData(AddonAttachments.LAST_SAFE_POS, Optional.of(player.position()));
        }
        MagicData magic = MagicData.getPlayerMagicData(player);
        RecastInstance instance = magic.getPlayerRecasts().getRecastInstance(spellId());
        if (instance == null || !(instance.getCastData() instanceof CocoonCastData data) || data.mob == null
                || player.isCreative() && !ServerConfigs.CREATIVE_MANA_COST.get()) {
            return;
        }
        int cost = upkeep(instance.getSpellLevel());
        if (magic.getMana() < cost) {
            drop(player, Reason.NO_MANA);
            return;
        }
        magic.setMana(magic.getMana() - cost);
        PacketDistributor.sendToPlayer(player, new SyncManaPacket(magic));
    }

    /** One hit of a quarter of the player's max health or more (after armour) shakes the cocoon loose. */
    public static void onDamagePost(LivingDamageEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player && event.getNewDamage() >= player.getMaxHealth() * 0.25f
                && !Burrow.isEjectPenalty(event.getSource())) {
            drop(player, Reason.BIG_HIT);
        }
    }

    /** Released before the player is saved, so a logged-out player never holds a mob. */
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            drop(player, Reason.LOGOUT);
        }
    }

    public static void onGameModeChange(PlayerEvent.PlayerChangeGameModeEvent event) {
        if (event.getNewGameMode() == GameType.SPECTATOR && event.getEntity() instanceof ServerPlayer player) {
            drop(player, Reason.SPECTATOR);
        }
    }

    /** A dimension change keeps the cocoon (it is recast data); the clients re-create it. The old safe spot is elsewhere. */
    public static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            player.removeData(AddonAttachments.LAST_SAFE_POS);
            Dissolution.broadcastState(player);
        }
    }

    /** A player can come back carrying (recasts are saved): tell the clients. */
    public static void onLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            Dissolution.broadcastState(player);
        }
    }

    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            Dissolution.broadcastState(player);
        }
    }
}
