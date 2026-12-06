package dev.ironsaddon.burrow;

import dev.ironsaddon.IronsAddon;
import dev.ironsaddon.client.ClientState;
import dev.ironsaddon.deep.Allies;
import dev.ironsaddon.deep.Dissolution;
import dev.ironsaddon.registry.AddonAttachments;
import dev.ironsaddon.registry.AddonSpells;
import dev.ironsaddon.spells.DeepBurrowSpell;
import io.redspace.ironsspellbooks.api.events.SpellPreCastEvent;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import io.redspace.ironsspellbooks.capabilities.magic.CooldownInstance;
import io.redspace.ironsspellbooks.capabilities.magic.PlayerRecasts;
import io.redspace.ironsspellbooks.capabilities.magic.RecastInstance;
import io.redspace.ironsspellbooks.capabilities.magic.RecastResult;
import io.redspace.ironsspellbooks.config.ServerConfigs;
import io.redspace.ironsspellbooks.network.casting.SyncCooldownPacket;
import io.redspace.ironsspellbooks.network.SyncManaPacket;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.NeoForgeMod;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import java.util.List;
import java.util.Optional;

/**
 * Deep Burrow: the player passes through {@link #BURROWABLE} rock (empty collision shape, see
 * {@code BlockStateCollisionMixin}), flies through it with its own CREATIVE_FLIGHT modifier, pays upkeep, and leaves
 * the rock in one of three ways ({@link End}).
 */
public final class Burrow {
    public static final TagKey<Block> BURROWABLE = TagKey.create(Registries.BLOCK, IronsAddon.id("burrowable"));
    public static final ResourceLocation FLIGHT_ID = IronsAddon.id("burrow_flight");
    /** Ticks out of rock before the dive ends: a 1-block crack does not end it. */
    public static final int CRACK_BUFFER = 10;
    /** Extra ticks right after the cast to sink into the floor before the crack buffer counts. */
    public static final int DIVE_GRACE = 20;
    /** abilities.flyingSpeed that matches walking speed (creative 0.05 flies ~10.9 m/s, walking is ~4.3 m/s). */
    public static final float WALK_FLY_SPEED = 0.02f;
    private static final float DEFAULT_FLY_SPEED = 0.05f;
    private static final double PUSH_RADIUS = 3.5;
    private static final int NEARBY_AIR = 2;
    private static final int EJECT_UP = 12;
    private static final float POCKET_MANA = 30;
    private static final int POCKET_SLOWNESS_TICKS = 30;
    private static final int EJECT_EFFECT_TICKS = 80;
    private static final double AGGRO_DROP_RANGE = 32;

    /** How a dive ends. */
    public enum End { SURFACED, POCKET, EJECT }

    /**
     * A live dive. {@code endTime}: game time of the hard limit; {@code outOfRockTicks}: negative during the dive grace;
     * {@code enteredRock}: the body has been in rock at least once (no sonic push otherwise).
     */
    public record BurrowState(long endTime, Vec3 entry, int level, int outOfRockTicks, boolean enteredRock) {
    }

    private Burrow() {
    }

    // ---- Blocks ----

    /** Rock the burrowed player passes through: tagged, and never a protected block. */
    public static boolean passable(BlockState state) {
        return state.is(BURROWABLE) && !neverPassable(state);
    }

    /** Solid for a burrowed player even when a pack tags it: block entities, fluids, bedrock and obsidian. */
    public static boolean neverPassable(BlockState state) {
        return state.hasBlockEntity() || !state.getFluidState().isEmpty()
                || state.is(Blocks.BEDROCK) || state.is(Blocks.OBSIDIAN) || state.is(Blocks.CRYING_OBSIDIAN);
    }

    // ---- State ----

    /** Server: the BURROW attachment. Client: the synced state. */
    public static boolean isBurrowed(Entity entity) {
        if (!(entity instanceof Player)) {
            return false;
        }
        return entity.level().isClientSide ? ClientState.isBurrowed(entity.getId()) : entity.hasData(AddonAttachments.BURROW);
    }

    /** Any part of the body inside a block that is solid for everyone else (the passable rock it is diving through). */
    public static boolean inRock(Player player) {
        return !player.level().noCollision(null, player.getBoundingBox().deflate(1e-3));
    }

    /** A cell an exit may pass through: burrowable rock, or nothing solid. Never bedrock, obsidian, builds. */
    private static boolean traversable(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return passable(state) || state.getCollisionShape(level, pos, CollisionContext.empty()).isEmpty();
    }

    /** Where the dive started, while burrowed (server). */
    public static Optional<Vec3> entry(Player player) {
        return player.hasData(AddonAttachments.BURROW) ? Optional.of(player.getData(AddonAttachments.BURROW).entry()) : Optional.empty();
    }

    public static float flySpeed(int level) {
        return (float) (DeepBurrowSpell.speed(level) * WALK_FLY_SPEED);
    }

    private static AbstractSpell spell() {
        return AddonSpells.DEEP_BURROW.get();
    }

    /** The block the player stands on is burrowable. */
    public static boolean standsOnBurrowable(Player player) {
        return passable(player.level().getBlockState(BlockPos.containing(player.getX(), player.getY() - 0.01, player.getZ())));
    }

    // ---- Start ----

    /** The first cast: dive state, the manual-cancel recast, flight, and mobs lose the player. */
    public static void start(ServerPlayer player, int level, CastSource source, MagicData magic) {
        int ticks = DeepBurrowSpell.maxTicks(level);
        player.setData(AddonAttachments.BURROW, new BurrowState(player.level().getGameTime() + ticks, player.position(), level, -DIVE_GRACE, false));
        AbstractSpell spell = spell();
        // Our own timer ends the dive; the recast lives a second longer as a backstop.
        magic.getPlayerRecasts().addRecast(new RecastInstance(spell.getSpellId(), level, spell.getRecastCount(level, player),
                ticks + 20, source, null), magic);
        AttributeInstance flight = player.getAttribute(NeoForgeMod.CREATIVE_FLIGHT);
        if (flight != null && !flight.hasModifier(FLIGHT_ID)) {
            flight.addTransientModifier(new AttributeModifier(FLIGHT_ID, 1, AttributeModifier.Operation.ADD_VALUE));
        }
        player.getAbilities().flying = true;
        player.getAbilities().setFlyingSpeed(flySpeed(level));
        player.onUpdateAbilities();
        player.resetFallDistance();
        // Sink into the floor like the Warden digging in.
        player.setDeltaMovement(0, -0.4, 0);
        player.hurtMarked = true;
        dropAggro(player);
        ServerLevel serverLevel = player.serverLevel();
        BlockState floor = serverLevel.getBlockState(BlockPos.containing(player.getX(), player.getY() - 0.01, player.getZ()));
        serverLevel.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, floor), player.getX(), player.getY(), player.getZ(),
                30, 0.4, 0.1, 0.4, 0.1);
        serverLevel.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.WARDEN_DIG, SoundSource.PLAYERS, 0.8f, 1.2f);
        Dissolution.broadcastState(player);
    }

    private static void dropAggro(ServerPlayer player) {
        AABB area = player.getBoundingBox().inflate(AGGRO_DROP_RANGE);
        for (Mob mob : player.level().getEntitiesOfClass(Mob.class, area)) {
            if (mob.getTarget() == player) {
                mob.setTarget(null);
            }
            var brain = mob.getBrain();
            if (brain.hasMemoryValue(MemoryModuleType.ATTACK_TARGET) && brain.getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null) == player) {
                brain.eraseMemory(MemoryModuleType.ATTACK_TARGET);
            }
        }
    }

    // ---- Tick ----

    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !player.hasData(AddonAttachments.BURROW) || !player.isAlive()) {
            return;
        }
        BurrowState state = player.getData(AddonAttachments.BURROW);
        // Flight stays on and at the dive's speed (double-tapping jump would otherwise drop the player through the rock).
        float speed = flySpeed(state.level());
        if (!player.getAbilities().flying || player.getAbilities().getFlyingSpeed() != speed) {
            player.getAbilities().flying = true;
            player.getAbilities().setFlyingSpeed(speed);
            player.onUpdateAbilities();
        }
        player.resetFallDistance();
        boolean inRock = inRock(player);
        if (player.level().getGameTime() >= state.endTime()) {
            end(player, inRock ? End.POCKET : End.SURFACED);
            return;
        }
        if (stuck(player)) {
            end(player, End.EJECT);
            return;
        }
        if (player.tickCount % 5 == 0 && !(player.isCreative() && !ServerConfigs.CREATIVE_MANA_COST.get())) {
            MagicData magic = MagicData.getPlayerMagicData(player);
            float cost = DeepBurrowSpell.upkeep(state.level()) / 4f;
            if (magic.getMana() < cost) {
                end(player, inRock ? End.EJECT : End.SURFACED);
                return;
            }
            magic.setMana(magic.getMana() - cost);
            PacketDistributor.sendToPlayer(player, new SyncManaPacket(magic));
        }
        int out = inRock ? 0 : state.outOfRockTicks() + 1;
        if (out >= CRACK_BUFFER) {
            end(player, End.SURFACED);
            return;
        }
        boolean entered = state.enteredRock() || inRock;
        if (out != state.outOfRockTicks() || entered != state.enteredRock()) {
            player.setData(AddonAttachments.BURROW, new BurrowState(state.endTime(), state.entry(), state.level(), out, entered));
        }
    }

    /** Inside a block that stays solid for the burrowed player (placed into them, or an unpassable block). */
    private static boolean stuck(ServerPlayer player) {
        for (VoxelShape shape : player.level().getBlockCollisions(player, player.getBoundingBox().deflate(1e-3))) {
            if (!shape.isEmpty()) {
                return true;
            }
        }
        return false;
    }

    // ---- End ----

    /** Ends the dive the {@code requested} way; a refused pocket becomes an eject. Returns the way it ended, null if not burrowed. */
    public static End end(ServerPlayer player, End requested) {
        return end(player, requested, true);
    }

    /**
     * The state is cleared first (normal collision again), then flight and the recast (whose end starts ISS's cooldown),
     * then the exit itself. {@code penalty} false: an eject without damage, effects or extra cooldown (logout).
     */
    public static End end(ServerPlayer player, End requested, boolean penalty) {
        if (!player.hasData(AddonAttachments.BURROW)) {
            return null;
        }
        BurrowState state = player.removeData(AddonAttachments.BURROW);
        removeFlight(player);
        PlayerRecasts recasts = MagicData.getPlayerMagicData(player).getPlayerRecasts();
        RecastInstance recast = recasts.getRecastInstance(spell().getSpellId());
        if (recast != null) {
            recasts.removeRecast(recast, RecastResult.USER_CANCEL);
        }
        End done = requested == End.EJECT ? eject(player, state, penalty) : leave(player, state, penalty);
        player.resetFallDistance();
        Dissolution.broadcastState(player);
        return done;
    }

    /** Death, dimension change: no exit, just the state, flight and recast gone. */
    public static void clear(ServerPlayer player) {
        if (player.hasData(AddonAttachments.BURROW)) {
            player.removeData(AddonAttachments.BURROW);
            removeFlight(player);
            PlayerRecasts recasts = MagicData.getPlayerMagicData(player).getPlayerRecasts();
            RecastInstance recast = recasts.getRecastInstance(spell().getSpellId());
            if (recast != null) {
                recasts.removeRecast(recast, RecastResult.USER_CANCEL);
            }
            Dissolution.broadcastState(player);
        }
    }

    /** Our modifier only: another source of flight (Dissolution, creative) keeps the player flying. */
    private static void removeFlight(ServerPlayer player) {
        AttributeInstance flight = player.getAttribute(NeoForgeMod.CREATIVE_FLIGHT);
        if (flight != null) {
            flight.removeModifier(FLIGHT_ID);
        }
        if (!player.mayFly()) {
            player.getAbilities().flying = false;
        }
        player.getAbilities().setFlyingSpeed(DEFAULT_FLY_SPEED); // Dissolution puts its own back on its next tick
        player.onUpdateAbilities();
    }

    /**
     * SURFACED and POCKET requests: surface where the body is free, else in the nearest free spot within 2 blocks
     * reachable through rock or air (no penalty), else carve a pocket, else eject.
     */
    private static End leave(ServerPlayer player, BurrowState state, boolean penalty) {
        ServerLevel level = player.serverLevel();
        if (!fits(level, player, player.position())) {
            Optional<Vec3> room = reachableRoom(level, player, NEARBY_AIR);
            if (room.isPresent()) {
                moveTo(player, room.get());
            } else if (pocket(player, state)) {
                return End.POCKET;
            } else {
                return eject(player, state, penalty);
            }
        }
        surface(player, state);
        return End.SURFACED;
    }

    /** A dash out along the look direction and, if the dive reached rock, a sonic push on non-allies around. */
    private static void surface(ServerPlayer player, BurrowState state) {
        ServerLevel level = player.serverLevel();
        Vec3 look = player.getLookAngle();
        player.setDeltaMovement(look.scale(0.6).add(0, 0.2, 0));
        player.hurtMarked = true;
        if (!state.enteredRock()) {
            return;
        }
        float damage = 2 + state.level();
        for (Mob mob : level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(PUSH_RADIUS))) {
            if (!mob.isAlive() || mob.distanceTo(player) > PUSH_RADIUS || Allies.sidesWith(mob, player) || Allies.isBoss(mob)) {
                continue;
            }
            mob.hurt(player.damageSources().sonicBoom(player), damage);
            mob.knockback(1.0, player.getX() - mob.getX(), player.getZ() - mob.getZ());
            mob.hurtMarked = true;
        }
        level.sendParticles(ParticleTypes.SONIC_BOOM, player.getX(), player.getY() + 1, player.getZ(), 1, 0, 0, 0, 0);
        level.sendParticles(ParticleTypes.SCULK_SOUL, player.getX(), player.getY() + 0.5, player.getZ(), 16, 1.2, 0.3, 1.2, 0.05);
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 0.5f, 1.6f);
    }

    /** A carved pocket. False: refused (protection, falling ceiling, cancelled break) or blocked. */
    private static boolean pocket(ServerPlayer player, BurrowState state) {
        ServerLevel level = player.serverLevel();
        BlockPos feet = player.blockPosition();
        List<BlockPos> cells = new ArrayList<>();
        int r = state.level() >= 3 ? 1 : 0;
        for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-r, 0, -r), feet.offset(r, 1, r))) {
            if (passable(level.getBlockState(pos))) {
                cells.add(pos.immutable());
            }
        }
        // The player's own 1x2 column must become free, or the pocket is useless.
        for (BlockPos pos : List.of(feet, feet.above())) {
            if (!cells.contains(pos) && !level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()) {
                return false;
            }
        }
        GameType mode = player.gameMode.getGameModeForPlayer();
        for (BlockPos pos : cells) {
            // Spawn protection, world border, adventure mode; and nothing that falls in after the dive.
            if (!level.mayInteract(player, pos) || player.blockActionRestricted(level, pos, mode)
                    || !cells.contains(pos.above()) && level.getBlockState(pos.above()).getBlock() instanceof FallingBlock) {
                return false;
            }
        }
        for (BlockPos pos : cells) {
            BlockEvent.BreakEvent event = new BlockEvent.BreakEvent(level, pos, level.getBlockState(pos), player);
            if (NeoForge.EVENT_BUS.post(event).isCanceled()) {
                return false;
            }
        }
        for (BlockPos pos : cells) {
            level.levelEvent(2001, pos, Block.getId(level.getBlockState(pos))); // break particles and sound
            level.removeBlock(pos, false);
        }
        Vec3 spot = Vec3.atBottomCenterOf(feet);
        if (!fits(level, player, spot)) {
            return false;
        }
        moveTo(player, spot);
        MagicData magic = MagicData.getPlayerMagicData(player);
        magic.setMana(Math.max(0, magic.getMana() - POCKET_MANA));
        PacketDistributor.sendToPlayer(player, new SyncManaPacket(magic));
        player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, POCKET_SLOWNESS_TICKS, 0));
        return true;
    }

    /**
     * Up to 12 blocks straight up into free air, climbing only through rock or air; else the entry if no block is in
     * the way there (entities ignored); else the player's respawn point (bed or anchor, else the safe world spawn).
     * Never through bedrock, obsidian or a build, never left inside a wall.
     */
    private static End eject(ServerPlayer player, BurrowState state, boolean penalty) {
        ServerLevel level = player.serverLevel();
        Optional<Vec3> target = climb(level, player, player.blockPosition(), 1, EJECT_UP)
                .or(() -> fitsBlocks(level, player, state.entry()) ? Optional.of(state.entry()) : Optional.empty());
        if (target.isPresent()) {
            moveTo(player, target.get());
        } else {
            // The vanilla respawn lookup; keepInventory=true so an anchor charge is not spent.
            DimensionTransition respawn = player.findRespawnPositionAndUseSpawnBlock(true, DimensionTransition.DO_NOTHING);
            if (respawn.newLevel() == level) {
                moveTo(player, respawn.pos());
            } else {
                player.teleportTo(respawn.newLevel(), respawn.pos().x, respawn.pos().y, respawn.pos().z, respawn.yRot(), respawn.xRot());
                player.setDeltaMovement(Vec3.ZERO);
            }
        }
        if (penalty) {
            player.hurt(new EjectPenalty(player.damageSources().magic().typeHolder()), 3 + state.level());
            player.addEffect(new MobEffectInstance(MobEffects.DARKNESS, EJECT_EFFECT_TICKS, 0));
            player.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, EJECT_EFFECT_TICKS, 0));
            // +30% on top of the cooldown ISS just started (none from scrolls or in creative without cooldowns).
            AbstractSpell spell = spell();
            MagicData magic = MagicData.getPlayerMagicData(player);
            CooldownInstance cooldown = magic.getPlayerCooldowns().getSpellCooldowns().get(spell.getSpellId());
            if (cooldown != null) {
                int scaled = Math.round(cooldown.getSpellCooldown() * 1.3f);
                magic.getPlayerCooldowns().addCooldown(spell, scaled);
                PacketDistributor.sendToPlayer(player, new SyncCooldownPacket(spell.getSpellId(), scaled));
            }
        }
        player.serverLevel().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BONE_BLOCK_BREAK, SoundSource.PLAYERS, 1, 0.6f);
        return End.EJECT;
    }

    /** The eject's own penalty damage (magic): it never counts as a big hit that shakes a carried cocoon loose. */
    private static final class EjectPenalty extends DamageSource {
        EjectPenalty(Holder<DamageType> type) {
            super(type);
        }
    }

    public static boolean isEjectPenalty(DamageSource source) {
        return source instanceof EjectPenalty;
    }

    /** The first spot {@code from..maxUp} blocks above {@code start} where the player fits, through traversable cells only. */
    private static Optional<Vec3> climb(Level level, Player player, BlockPos start, int from, int maxUp) {
        for (int i = 0; i <= maxUp + 1; i++) {
            if (!traversable(level, start.above(i))) {
                return Optional.empty();
            }
            int spot = i - 1; // a spot needs its feet and head cells, both checked by now
            if (spot >= from && spot >= 0 && fits(level, player, Vec3.atBottomCenterOf(start.above(spot)))) {
                return Optional.of(Vec3.atBottomCenterOf(start.above(spot)));
            }
        }
        return Optional.empty();
    }

    /**
     * The nearest spot within {@code radius} blocks where the standing player fits, reached from the feet through
     * traversable cells only (6-connected), so never through bedrock, obsidian or a build.
     */
    private static Optional<Vec3> reachableRoom(Level level, Player player, int radius) {
        BlockPos start = player.blockPosition();
        if (!traversable(level, start)) {
            return Optional.empty();
        }
        Vec3 best = null;
        double bestDist = Double.MAX_VALUE;
        Set<BlockPos> seen = new HashSet<>(List.of(start));
        ArrayDeque<BlockPos> queue = new ArrayDeque<>(List.of(start));
        while (!queue.isEmpty()) {
            BlockPos pos = queue.poll();
            Vec3 spot = Vec3.atBottomCenterOf(pos);
            double dist = spot.distanceToSqr(player.position());
            if (dist < bestDist && fits(level, player, spot)) {
                best = spot;
                bestDist = dist;
            }
            for (Direction side : Direction.values()) {
                BlockPos next = pos.relative(side);
                if (Math.abs(next.getX() - start.getX()) <= radius && Math.abs(next.getY() - start.getY()) <= radius
                        && Math.abs(next.getZ() - start.getZ()) <= radius && seen.add(next) && traversable(level, next)) {
                    queue.add(next);
                }
            }
        }
        return Optional.ofNullable(best);
    }

    /** No block collides with the standing player there (as for anyone not burrowed), and no lava. */
    private static boolean fits(Level level, Player player, Vec3 feet) {
        AABB box = player.getDimensions(Pose.STANDING).makeBoundingBox(feet);
        if (feet.y < level.getMinBuildHeight() || !level.noCollision(null, box)) {
            return false;
        }
        for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(box.minX, box.minY, box.minZ), BlockPos.containing(box.maxX, box.maxY, box.maxZ))) {
            if (level.getFluidState(pos).is(FluidTags.LAVA)) {
                return false;
            }
        }
        return true;
    }

    /** Like {@link #fits} but only blocks count: an entity (a boat, a mob) standing at the entry does not block it. */
    private static boolean fitsBlocks(Level level, Player player, Vec3 feet) {
        AABB box = player.getDimensions(Pose.STANDING).makeBoundingBox(feet);
        if (feet.y < level.getMinBuildHeight()) {
            return false;
        }
        for (VoxelShape shape : level.getBlockCollisions(null, box)) {
            if (!shape.isEmpty()) {
                return false;
            }
        }
        for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(box.minX, box.minY, box.minZ), BlockPos.containing(box.maxX, box.maxY, box.maxZ))) {
            if (level.getFluidState(pos).is(FluidTags.LAVA)) {
                return false;
            }
        }
        return true;
    }

    private static void moveTo(ServerPlayer player, Vec3 to) {
        player.teleportTo(to.x, to.y, to.z);
        player.setDeltaMovement(Vec3.ZERO);
        player.hurtMarked = true;
    }

    // ---- Listeners ----

    /** No suffocation in rock while burrowed. */
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (event.getSource().is(DamageTypes.IN_WALL) && !event.getEntity().level().isClientSide && isBurrowed(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    /** A rule of the shared target listener: no mob targets a burrowed player. Only cancels. */
    public static boolean refusesTarget(LivingChangeTargetEvent event) {
        return !event.getEntity().level().isClientSide
                && (isBurrowedPlayer(event.getOriginalAboutToBeSetTarget()) || isBurrowedPlayer(event.getNewAboutToBeSetTarget()));
    }

    private static boolean isBurrowedPlayer(LivingEntity target) {
        return target instanceof Player && isBurrowed(target);
    }

    /** After ISS's own DEATH handling (which may release a cocoon at the burrow entry). */
    public static void onDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            clear(player);
        }
    }

    /** The state is not saved: leave the rock before logging out, so the player never logs in inside a wall. */
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            end(player, End.EJECT, false);
        }
    }

    /** No spell is cast from inside the rock (no aiming through it); only the Deep Burrow recast, the manual cancel. */
    public static void onPreCast(SpellPreCastEvent event) {
        Player player = event.getEntity();
        if (!player.level().isClientSide && isBurrowed(player) && !event.getSpellId().equals(spell().getSpellId())) {
            event.setCanceled(true);
            player.displayClientMessage(Component.translatable("message.irons_addon.burrow_no_cast").withStyle(ChatFormatting.RED), true);
        }
    }

    /**
     * After a crash mid-dive the saved abilities keep the dive's flight and the player loads inside the rock with no
     * dive: give the flight back and leave the rock (no penalty).
     */
    public static void onLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.hasData(AddonAttachments.BURROW)
                || player.isSpectator()) {
            return;
        }
        AttributeInstance flight = player.getAttribute(NeoForgeMod.CREATIVE_FLIGHT);
        float speed = player.getAbilities().getFlyingSpeed();
        boolean leftover = flight != null && flight.hasModifier(FLIGHT_ID)
                || speed == flySpeed(1) || speed == flySpeed(2) || speed == flySpeed(3);
        if (leftover) {
            removeFlight(player);
        }
        if (inRock(player)) {
            eject(player, new BurrowState(0, player.position(), 1, 0, true), false);
        }
    }

    public static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            clear(player);
        }
    }
}
