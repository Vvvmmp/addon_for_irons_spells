package dev.ironsaddon.discord;

import dev.ironsaddon.IronsAddon;
import dev.ironsaddon.deep.Allies;
import dev.ironsaddon.mixin.LivingEntityAccessor;
import dev.ironsaddon.mixin.MeleeAttackGoalAccessor;
import dev.ironsaddon.registry.AddonAttachments;
import dev.ironsaddon.registry.AddonEffects;
import dev.ironsaddon.registry.AddonSpells;
import dev.ironsaddon.spells.AbyssalDiscordSpell;
import io.redspace.ironsspellbooks.damage.DamageSources;
import io.redspace.ironsspellbooks.damage.SpellDamageSource;
import net.minecraft.network.protocol.game.ClientboundRemoveMobEffectPacket;
import net.minecraft.network.protocol.game.ClientboundUpdateMobEffectPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Abyssal Madness: a mad mob turns on other mobs (never on players, the caster or the caster's allies), moves and
 * strikes faster, panics if it cannot fight, and bursts with Eldritch force when it dies.
 */
public final class Madness {
    /** How far a mad mob looks for a target. */
    public static final double PICK_RANGE = 14;
    /** Ticks between target re-picks. */
    public static final int REPICK_TICKS = 10;
    /** A mad creeper blows up when its target is this close. */
    public static final double CREEPER_RANGE = 3;
    /** A burst infects a healthy mob for 4 s, or adds 2 s to a mad one. */
    public static final int INFECT_TICKS = 80;
    public static final int EXTEND_TICKS = 40;

    /** Harmful; amplifier = spell level - 1. Movement speed via a level curve; its goals are (re)attached every tick. */
    public static final class MadnessEffect extends MobEffect {
        public MadnessEffect() {
            super(MobEffectCategory.HARMFUL, 0x3A1450);
            addAttributeModifier(Attributes.MOVEMENT_SPEED, IronsAddon.id("madness_speed"), AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL,
                    amplifier -> speedBonus(amplifier + 1));
        }

        @Override
        public boolean shouldApplyEffectTickThisTick(int duration, int amplifier) {
            return true;
        }

        /** Outside any goal-set iteration: safe to add goals here (also restores them after a chunk reload). */
        @Override
        public boolean applyEffectTick(LivingEntity entity, int amplifier) {
            if (entity instanceof Mob mob && !mob.level().isClientSide) {
                ensureGoals(mob);
                scaleBrainCooldown(mob, amplifier);
            }
            return true;
        }
    }

    private Madness() {
    }

    // ---- Numbers ----

    /** Movement and melee speed bonus: +20% / +25% / +35%. */
    public static double speedBonus(int level) {
        return switch (level) {
            case 0, 1 -> 0.20;
            case 2 -> 0.25;
            default -> 0.35;
        };
    }

    /** Death burst radius: 3.5 / 4.5 / 5.5. */
    public static double burstRadius(int level) {
        return 2.5 + level;
    }

    /** Death burst damage: (4 / 6 / 8 + 12% of the dead mob's max health) × power, capped at 20. */
    public static float burstDamage(int level, float deadMaxHp, float power) {
        return Math.min(20f, (2 + 2 * level + 0.12f * deadMaxHp) * power);
    }

    /** Never maddened: players, non-mobs, bosses, invulnerable entities and the caster's allies. */
    public static boolean immune(Entity entity, Player caster) {
        return entity instanceof Player || !(entity instanceof Mob mob) || Allies.isBoss(entity) || entity.isInvulnerable()
                || Allies.sidesWith(mob, caster);
    }

    // ---- Applying and ending ----

    /** Maddens {@code mob} for {@code ticks}. False if it is immune or the effect was refused or not improved. */
    public static boolean apply(Mob mob, ServerPlayer caster, int level, int generation, int ticks) {
        if (!mob.isAlive() || immune(mob, caster)) {
            return false;
        }
        MobEffectInstance madness = new MobEffectInstance(AddonEffects.MADNESS, ticks, Math.max(0, level - 1));
        if (!mob.addEffect(madness, caster)) {
            return false;
        }
        mob.setData(AddonAttachments.MADNESS_CASTER, Optional.of(caster.getUUID()));
        mob.setData(AddonAttachments.MADNESS_GEN, generation);
        mob.setData(AddonAttachments.MADNESS_LEVEL, Math.max(1, level));
        if (mob instanceof NeutralMob neutral) {
            neutral.stopBeingAngry();
        }
        setTarget(mob, null);
        mob.getBrain().eraseMemory(MemoryModuleType.ANGRY_AT);
        sync(mob);
        return true;
    }

    /** A burst on an already mad mob: +2 s, keeping its generation and caster. */
    private static void extend(Mob mob, MobEffectInstance current) {
        mob.addEffect(new MobEffectInstance(AddonEffects.MADNESS, current.getDuration() + EXTEND_TICKS, current.getAmplifier(),
                current.isAmbient(), current.isVisible(), current.showIcon()));
        sync(mob);
    }

    /** Vanilla does not send a mob's effects to its watchers. */
    private static void sync(Mob mob) {
        MobEffectInstance madness = mob.getEffect(AddonEffects.MADNESS);
        if (madness != null && mob.level() instanceof ServerLevel level) {
            level.getChunkSource().broadcast(mob, new ClientboundUpdateMobEffectPacket(mob.getId(), madness, false));
        }
    }

    private static void end(LivingEntity entity) {
        if (!(entity instanceof Mob mob) || !(mob.level() instanceof ServerLevel level)) {
            return;
        }
        List<Goal> goals = new ArrayList<>();
        mob.targetSelector.getAvailableGoals().stream().map(WrappedGoal::getGoal).filter(MadTargetGoal.class::isInstance).forEach(goals::add);
        goals.forEach(mob.targetSelector::removeGoal); // removeGoal stops a running goal and frees its flags
        goals.clear();
        mob.goalSelector.getAvailableGoals().stream().map(WrappedGoal::getGoal).filter(MadPanicGoal.class::isInstance).forEach(goals::add);
        goals.forEach(mob.goalSelector::removeGoal);
        mob.removeData(AddonAttachments.MADNESS_CASTER);
        mob.removeData(AddonAttachments.MADNESS_GEN);
        mob.removeData(AddonAttachments.MADNESS_LEVEL);
        setTarget(mob, null);
        level.getChunkSource().broadcast(mob, new ClientboundRemoveMobEffectPacket(mob.getId(), AddonEffects.MADNESS));
    }

    private static void ensureGoals(Mob mob) {
        if (mob.targetSelector.getAvailableGoals().stream().noneMatch(g -> g.getGoal() instanceof MadTargetGoal)) {
            mob.targetSelector.addGoal(0, new MadTargetGoal(mob));
            if (peaceful(mob) && mob instanceof PathfinderMob pathfinder) {
                mob.goalSelector.addGoal(0, new MadPanicGoal(pathfinder));
            }
        }
    }

    // ---- Targeting ----

    /** A mob with no attack of its own. */
    private static boolean peaceful(Mob mob) {
        return mob.getAttribute(Attributes.ATTACK_DAMAGE) == null;
    }

    @Nullable
    private static UUID casterId(Mob mob) {
        return mob.getData(AddonAttachments.MADNESS_CASTER).orElse(null);
    }

    @Nullable
    private static Player caster(Mob mob) {
        UUID id = casterId(mob);
        return id == null ? null : mob.level().getPlayerByUUID(id);
    }

    /** What a mad mob may never target: itself, any player, the caster's allies (also while the caster is offline). */
    private static boolean refused(Mob mad, @Nullable LivingEntity target) {
        if (target == null) {
            return false;
        }
        if (target == mad || target instanceof Player) {
            return true;
        }
        if (!(target instanceof Mob other)) {
            return false;
        }
        Player caster = caster(mad);
        if (caster != null) {
            return Allies.sidesWith(other, caster);
        }
        UUID id = casterId(mad);
        return id != null && other instanceof OwnableEntity pet && id.equals(pet.getOwnerUUID());
    }

    /**
     * The Madness rule of the shared target-change listener: a mad mob refuses a target the rule forbids. Both the
     * original and the current proposal are checked, so a rule that redirected first cannot launder a refused target.
     */
    public static boolean refusesTarget(LivingChangeTargetEvent event) {
        return event.getEntity() instanceof Mob mob && !mob.level().isClientSide && mob.hasEffect(AddonEffects.MADNESS)
                && (refused(mob, event.getOriginalAboutToBeSetTarget()) || refused(mob, event.getNewAboutToBeSetTarget()));
    }

    private static boolean usesBrainTarget(Mob mob) {
        return mob.getBrain().checkMemory(MemoryModuleType.ATTACK_TARGET, MemoryStatus.REGISTERED);
    }

    @Nullable
    private static LivingEntity target(Mob mob) {
        return usesBrainTarget(mob) ? mob.getBrain().getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null) : mob.getTarget();
    }

    private static void setTarget(Mob mob, @Nullable LivingEntity target) {
        Brain<?> brain = mob.getBrain();
        if (usesBrainTarget(mob)) {
            if (target == null) {
                brain.eraseMemory(MemoryModuleType.ATTACK_TARGET);
            } else {
                brain.setMemory(MemoryModuleType.ATTACK_TARGET, target);
            }
        }
        mob.setTarget(target);
    }

    /** Nearest other mad mob in range; else the nearest hostile or neutral mob. */
    @Nullable
    private static Mob pick(Mob mad) {
        List<Mob> candidates = mad.level().getEntitiesOfClass(Mob.class, mad.getBoundingBox().inflate(PICK_RANGE),
                m -> m != mad && m.isAlive() && !m.isInvulnerable() && m.distanceToSqr(mad) <= PICK_RANGE * PICK_RANGE && !refused(mad, m));
        Comparator<Mob> nearest = Comparator.comparingDouble(m -> m.distanceToSqr(mad));
        return candidates.stream().filter(m -> m.hasEffect(AddonEffects.MADNESS)).min(nearest)
                .or(() -> candidates.stream().filter(m -> m instanceof Enemy || m instanceof NeutralMob).min(nearest))
                .orElse(null);
    }

    /** Priority 0 on the target selector: holds the TARGET flag while mad, so no vanilla target goal runs. */
    private static final class MadTargetGoal extends Goal {
        private final Mob mob;
        private int repick;

        MadTargetGoal(Mob mob) {
            this.mob = mob;
            setFlags(EnumSet.of(Flag.TARGET));
        }

        @Override
        public boolean canUse() {
            return mob.hasEffect(AddonEffects.MADNESS);
        }

        @Override
        public boolean canContinueToUse() {
            return canUse();
        }

        @Override
        public boolean requiresUpdateEveryTick() {
            return true;
        }

        @Override
        public void start() {
            repick = 0;
        }

        @Override
        public void tick() {
            LivingEntity current = target(mob);
            if (current != null && (!current.isAlive() || refused(mob, current))) {
                setTarget(mob, null);
                current = null;
            }
            if (--repick <= 0 && !peaceful(mob)) {
                repick = REPICK_TICKS;
                Mob pick = pick(mob);
                if (pick != null && pick != current) {
                    setTarget(mob, pick);
                    current = target(mob);
                }
            }
            if (mob instanceof Creeper creeper && current != null && creeper.distanceToSqr(current) <= CREEPER_RANGE * CREEPER_RANGE) {
                explode(creeper);
            }
        }
    }

    /** A peaceful mad mob runs to a random spot every second. */
    private static final class MadPanicGoal extends Goal {
        private final PathfinderMob mob;
        private int cooldown;

        MadPanicGoal(PathfinderMob mob) {
            this.mob = mob;
            setFlags(EnumSet.of(Flag.MOVE));
        }

        @Override
        public boolean canUse() {
            return mob.hasEffect(AddonEffects.MADNESS);
        }

        @Override
        public boolean canContinueToUse() {
            return canUse();
        }

        @Override
        public boolean requiresUpdateEveryTick() {
            return true;
        }

        @Override
        public void start() {
            cooldown = 0;
        }

        @Override
        public void tick() {
            if (--cooldown <= 0) {
                cooldown = 20;
                Vec3 to = DefaultRandomPos.getPos(mob, 5, 4);
                if (to != null) {
                    mob.getNavigation().moveTo(to.x, to.y, to.z, 1.5);
                }
            }
        }

        @Override
        public void stop() {
            mob.getNavigation().stop();
        }
    }

    /** No block damage; the caster and the caster's allies are spared. */
    private static void explode(Creeper creeper) {
        Player caster = caster(creeper);
        ExplosionDamageCalculator spare = new ExplosionDamageCalculator() {
            @Override
            public boolean shouldDamageEntity(Explosion explosion, Entity entity) {
                if (caster != null && (entity == caster || entity instanceof Mob mob && Allies.sidesWith(mob, caster))) {
                    return false;
                }
                return super.shouldDamageEntity(explosion, entity);
            }
        };
        float radius = 3 * (creeper.isPowered() ? 2 : 1);
        creeper.level().explode(creeper, null, spare, creeper.getX(), creeper.getY(), creeper.getZ(), radius, false,
                Level.ExplosionInteraction.NONE);
        creeper.discard();
    }

    // ---- Melee speed ----

    /** The mob's melee goal (a running one first), for the cooldown accessor. */
    public static Optional<MeleeAttackGoal> meleeGoal(Mob mob) {
        return mob.goalSelector.getAvailableGoals().stream()
                .filter(g -> g.getGoal() instanceof MeleeAttackGoal)
                .min(Comparator.comparing((WrappedGoal g) -> !g.isRunning()))
                .map(g -> (MeleeAttackGoal) g.getGoal());
    }

    /** Vanilla melee ignores attack speed: cut the fresh cooldown by 1 / (1 + bonus) instead. */
    private static void hasten(Mob attacker, MobEffectInstance madness) {
        double factor = 1 + speedBonus(madness.getAmplifier() + 1);
        meleeGoal(attacker).ifPresent(goal -> {
            MeleeAttackGoalAccessor cooldown = (MeleeAttackGoalAccessor) goal;
            int ticks = cooldown.irons_addon$getTicksUntilNextAttack();
            if (ticks > 0 && ticks == cooldown.irons_addon$getAttackInterval()) { // just reset by this hit: scale once
                cooldown.irons_addon$setTicksUntilNextAttack((int) (ticks / factor));
            }
        });
        // Brain melee (MeleeAttack) sets ATTACK_COOLING_DOWN only after doHurtTarget returns, so mark it and scale next tick.
        if (attacker.getBrain().checkMemory(MemoryModuleType.ATTACK_COOLING_DOWN, MemoryStatus.REGISTERED)) {
            attacker.setData(AddonAttachments.MADNESS_COOLDOWN_PENDING, true);
        }
    }

    /** From the effect tick, which runs before the brain in the same entity tick: cut the fresh brain cooldown once. */
    private static void scaleBrainCooldown(Mob mob, int amplifier) {
        if (!mob.getData(AddonAttachments.MADNESS_COOLDOWN_PENDING)) {
            return;
        }
        mob.setData(AddonAttachments.MADNESS_COOLDOWN_PENDING, false);
        Brain<?> brain = mob.getBrain();
        if (brain.hasMemoryValue(MemoryModuleType.ATTACK_COOLING_DOWN)) {
            long left = brain.getTimeUntilExpiry(MemoryModuleType.ATTACK_COOLING_DOWN);
            if (left > 0) {
                brain.setMemoryWithExpiry(MemoryModuleType.ATTACK_COOLING_DOWN, true, (long) (left / (1 + speedBonus(amplifier + 1))));
            }
        }
    }

    // ---- Events ----

    /**
     * Provokes only a direct hit by the caster: the caster itself, or a non-spell projectile it owns.
     * Spell damage (AoE zones and spell projectiles included, also the own burst) and other go-betweens do not.
     */
    private static boolean isDirectCasterHit(DamageSource source, @Nullable UUID casterId) {
        // Deep Burrow's surfacing push (sonic boom) is the caster's spell too.
        if (casterId == null || source instanceof SpellDamageSource || source.is(DamageTypes.SONIC_BOOM) || !(source.getEntity() instanceof Player player)
                || !player.getUUID().equals(casterId)) {
            return false;
        }
        Entity direct = source.getDirectEntity();
        return direct == player || direct instanceof Projectile projectile && projectile.getOwner() == player;
    }

    /** Provocation (the caster hits a mad mob: Madness ends, it turns on the caster) and the faster melee. */
    public static void onDamagePost(LivingDamageEvent.Post event) {
        DamageSource source = event.getSource();
        // A lethal hit keeps the Madness, so the mob still bursts.
        if (event.getEntity() instanceof Mob victim && !victim.level().isClientSide && victim.isAlive() && victim.hasEffect(AddonEffects.MADNESS)
                && isDirectCasterHit(source, casterId(victim)) && source.getEntity() instanceof Player player) {
            victim.removeEffect(AddonEffects.MADNESS); // ends first, so the rule no longer refuses the caster
            setTarget(victim, player);
        }
        if (source.getEntity() instanceof Mob attacker && source.getDirectEntity() == attacker && !attacker.level().isClientSide) {
            MobEffectInstance madness = attacker.getEffect(AddonEffects.MADNESS);
            if (madness != null) {
                hasten(attacker, madness);
            }
        }
    }

    /** The death burst: Eldritch damage around the dead mob; a gen-0 burst also spreads the Madness once. */
    public static void onDeath(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof Mob dead) || !(dead.level() instanceof ServerLevel level) || !dead.hasEffect(AddonEffects.MADNESS)
                || !(caster(dead) instanceof ServerPlayer caster)) {
            return;
        }
        int spellLevel = dead.getData(AddonAttachments.MADNESS_LEVEL);
        boolean infects = dead.getData(AddonAttachments.MADNESS_GEN) == 0;
        AbyssalDiscordSpell spell = AddonSpells.ABYSSAL_DISCORD.get();
        float damage = burstDamage(spellLevel, dead.getMaxHealth(), spell.getEntityPowerMultiplier(caster));
        double radius = burstRadius(spellLevel);
        for (Mob mob : level.getEntitiesOfClass(Mob.class, dead.getBoundingBox().inflate(radius),
                m -> m != dead && m.isAlive() && m.distanceToSqr(dead) <= radius * radius)) {
            if (Allies.sidesWith(mob, caster)) {
                continue;
            }
            if (infects && !immune(mob, caster)) {
                MobEffectInstance current = mob.getEffect(AddonEffects.MADNESS);
                if (current != null) {
                    extend(mob, current);
                } else {
                    apply(mob, caster, spellLevel, 1, INFECT_TICKS);
                }
            }
            boolean hostile = hostileTo(mob, caster);
            DamageSources.applyDamage(mob, damage, spell.getDamageSource(dead, caster));
            if (mob.isAlive()) {
                forgiveBurst(mob, caster, hostile);
            }
        }
    }

    /** A memory, or empty when the brain does not register it (getMemory would throw). */
    private static <U> Optional<U> memory(Brain<?> brain, MemoryModuleType<U> type) {
        return brain.checkMemory(type, MemoryStatus.REGISTERED) ? brain.getMemory(type) : Optional.empty();
    }

    private static boolean hostileTo(Mob mob, ServerPlayer caster) {
        Brain<?> brain = mob.getBrain();
        return mob.getTarget() == caster || memory(brain, MemoryModuleType.ATTACK_TARGET).orElse(null) == caster
                || memory(brain, MemoryModuleType.ANGRY_AT).filter(caster.getUUID()::equals).isPresent()
                || mob instanceof NeutralMob neutral && caster.getUUID().equals(neutral.getPersistentAngerTarget());
    }

    /**
     * The burst keeps the kill credit (lastHurtByPlayer) but must not turn its victims on the caster: drop the
     * retaliation it caused (revenge memory, brain hurt/anger memories, a fresh anger or target). A mob that was
     * already hostile to the caster before the hit stays so.
     */
    private static void forgiveBurst(Mob mob, ServerPlayer caster, boolean wasHostile) {
        if (mob.getLastHurtByMob() == caster) {
            mob.setLastHurtByMob(null);
        }
        DamageSource last = mob.getLastDamageSource();
        if (last != null && last.getEntity() == caster) { // else the HurtBySensor refills HURT_BY from it
            ((LivingEntityAccessor) mob).irons_addon$setLastDamageSource(null);
        }
        Brain<?> brain = mob.getBrain();
        if (memory(brain, MemoryModuleType.HURT_BY_ENTITY).orElse(null) == caster) {
            brain.eraseMemory(MemoryModuleType.HURT_BY_ENTITY);
        }
        if (memory(brain, MemoryModuleType.HURT_BY).filter(s -> s.getEntity() == caster).isPresent()) {
            brain.eraseMemory(MemoryModuleType.HURT_BY);
        }
        if (wasHostile) {
            return;
        }
        if (memory(brain, MemoryModuleType.ANGRY_AT).filter(caster.getUUID()::equals).isPresent()) {
            brain.eraseMemory(MemoryModuleType.ANGRY_AT);
        }
        if (memory(brain, MemoryModuleType.ATTACK_TARGET).orElse(null) == caster) {
            brain.eraseMemory(MemoryModuleType.ATTACK_TARGET);
        }
        if (mob.getTarget() == caster) {
            mob.setTarget(null);
        }
        if (mob instanceof NeutralMob neutral && caster.getUUID().equals(neutral.getPersistentAngerTarget())) {
            neutral.stopBeingAngry();
        }
    }

    public static void onEffectRemoved(MobEffectEvent.Remove event) {
        if (event.getEffect().is(AddonEffects.MADNESS)) {
            end(event.getEntity());
        }
    }

    public static void onEffectExpired(MobEffectEvent.Expired event) {
        if (event.getEffectInstance() != null && event.getEffectInstance().is(AddonEffects.MADNESS)) {
            end(event.getEntity());
        }
    }

    /** A player who starts watching a mad mob learns about its Madness. */
    public static void onStartTracking(PlayerEvent.StartTracking event) {
        if (event.getTarget() instanceof Mob mob && event.getEntity() instanceof ServerPlayer tracker) {
            MobEffectInstance madness = mob.getEffect(AddonEffects.MADNESS);
            if (madness != null) {
                tracker.connection.send(new ClientboundUpdateMobEffectPacket(mob.getId(), madness, false));
            }
        }
    }
}
