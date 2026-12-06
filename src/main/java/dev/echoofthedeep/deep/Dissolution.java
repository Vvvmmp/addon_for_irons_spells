package dev.echoofthedeep.deep;

import dev.echoofthedeep.EchoOfTheDeep;
import dev.echoofthedeep.network.PlayerStatePayload;
import dev.echoofthedeep.registry.AddonAttachments;
import dev.echoofthedeep.registry.AddonItems;
import io.redspace.ironsspellbooks.api.events.SpellOnCastEvent;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.registry.AttributeRegistry;
import io.redspace.ironsspellbooks.entity.mobs.IMagicSummon;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForgeMod;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import top.theillusivec4.curios.api.CuriosApi;

import javax.annotation.Nullable;

/**
 * Dissolution, the Echo of the Deep talisman's effect: the wearer is untouchable by everything but the void, /kill and hunger,
 * at the price of max mana capped at {@link #MANA_CAP} and half mana regeneration. Harming anything (also through
 * summons, pets, lingering spells and projectiles) or casting any spell reveals the wearer for
 * {@link #REVEAL_TICKS} ticks: full mana pool, but mortal. While dissolved the wearer flies (slower than creative) and
 * is drawn as a particle cloud; revealed in the air, the wearer drops straight onto the ground below.
 */
public final class Dissolution {
    public static final int REVEAL_TICKS = 80;
    public static final double MANA_CAP = 400;
    public static final ResourceLocation MANA_CAP_ID = EchoOfTheDeep.id("dissolution_cap");
    public static final ResourceLocation REGEN_ID = EchoOfTheDeep.id("dissolution_regen");
    public static final ResourceLocation FLIGHT_ID = EchoOfTheDeep.id("dissolution_flight");
    /** 60% of creative flight. */
    public static final float FLY_SPEED = 0.03f;
    private static final float DEFAULT_FLY_SPEED = 0.05f;
    /** How often the state is re-sent even without a change. */
    private static final int RESYNC_TICKS = 100;
    public static final TagKey<DamageType> PIERCES = TagKey.create(Registries.DAMAGE_TYPE, EchoOfTheDeep.id("pierces_dissolution"));

    private Dissolution() {
    }

    /** The talisman sits in an equipped Curios slot (not a cosmetic one). */
    public static boolean wearsTalisman(Player player) {
        return CuriosApi.getCuriosInventory(player)
                .flatMap(inventory -> inventory.findFirstCurio(stack -> stack.is(AddonItems.ECHO_AMULET.get())))
                .isPresent();
    }

    public static boolean isDissolved(Player player) {
        return wearsTalisman(player) && player.level().getGameTime() >= player.getData(AddonAttachments.REVEALED_UNTIL);
    }

    /** Restarts the reveal timer; a longer reveal already running (a lasting poison) is kept. */
    public static void reveal(Player player) {
        long until = player.level().getGameTime() + REVEAL_TICKS;
        player.setData(AddonAttachments.REVEALED_UNTIL, Math.max(player.getData(AddonAttachments.REVEALED_UNTIL), until));
    }

    public static void onPlayerTick(PlayerTickEvent.Post event) {
        Player player = event.getEntity();
        if (player.level().isClientSide) {
            return;
        }
        boolean dissolved = isDissolved(player);
        updateFlight(player, dissolved);
        boolean wasDissolved = player.getData(AddonAttachments.WAS_DISSOLVED);
        if (wasDissolved != dissolved) {
            player.setData(AddonAttachments.WAS_DISSOLVED, dissolved);
            // Creative, spectator (or any other) flight keeps the player in the air: only a player left without flight lands.
            if (wasDissolved && !player.onGround() && !player.mayFly()) {
                land(player);
            }
            if (dissolved) {
                dropTargets(player);
            }
            if (player instanceof ServerPlayer serverPlayer) {
                broadcastState(serverPlayer);
            }
        } else if (player.tickCount % RESYNC_TICKS == 0 && player instanceof ServerPlayer serverPlayer) {
            broadcastState(serverPlayer); // a missed packet must not leave anyone drawn as cubes
        }
        AttributeInstance maxMana = player.getAttribute(AttributeRegistry.MAX_MANA);
        AttributeInstance regen = player.getAttribute(AttributeRegistry.MANA_REGEN);
        if (maxMana == null || regen == null) {
            return;
        }
        if (!dissolved) {
            maxMana.removeModifier(MANA_CAP_ID);
            regen.removeModifier(REGEN_ID);
            return;
        }
        capMana(maxMana);
        if (!regen.hasModifier(REGEN_ID)) {
            regen.addTransientModifier(new AttributeModifier(REGEN_ID, -0.5, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        }
        MagicData magic = MagicData.getPlayerMagicData(player);
        if (magic.getMana() > MANA_CAP) {
            magic.setMana((float) MANA_CAP);
        }
    }

    /**
     * Dissolution's own CREATIVE_FLIGHT modifier. Removing it ends flying only when no other source (creative, spectator,
     * another modifier) still grants flight.
     */
    private static void updateFlight(Player player, boolean dissolved) {
        AttributeInstance flight = player.getAttribute(NeoForgeMod.CREATIVE_FLIGHT);
        if (flight == null) {
            return;
        }
        boolean gameModeFlight = player.isCreative() || player.isSpectator();
        if (dissolved) {
            if (!flight.hasModifier(FLIGHT_ID)) {
                flight.addTransientModifier(new AttributeModifier(FLIGHT_ID, 1, AttributeModifier.Operation.ADD_VALUE));
            }
            if (!gameModeFlight && player.getAbilities().getFlyingSpeed() != FLY_SPEED) {
                player.getAbilities().setFlyingSpeed(FLY_SPEED);
                player.onUpdateAbilities();
            }
        } else if (flight.hasModifier(FLIGHT_ID)) {
            flight.removeModifier(FLIGHT_ID);
            if (!player.mayFly()) {
                player.getAbilities().flying = false;
                player.getAbilities().setFlyingSpeed(DEFAULT_FLY_SPEED);
            } else if (gameModeFlight && player.getAbilities().getFlyingSpeed() == FLY_SPEED) {
                player.getAbilities().setFlyingSpeed(DEFAULT_FLY_SPEED);
            }
            player.onUpdateAbilities();
        }
    }

    /** The Warden and bosses are not fooled by dissolution. */
    private static boolean exempt(LivingEntity mob) {
        return mob.getType() == EntityType.WARDEN || mob.getType().is(Tags.EntityTypes.BOSSES);
    }

    /**
     * Mobs do not pick a dissolved player as a new target, nor a revealed one unless that mob was hit by them. The
     * proposal is checked as originally made, so a redirect cannot launder it.
     */
    public static boolean refusesTarget(LivingChangeTargetEvent event) {
        LivingEntity mob = event.getEntity();
        if (mob.level().isClientSide || exempt(mob)) {
            return false;
        }
        return refuses(mob, event.getOriginalAboutToBeSetTarget()) || refuses(mob, event.getNewAboutToBeSetTarget());
    }

    public static void onChangeTarget(LivingChangeTargetEvent event) {
        if (refusesTarget(event)) {
            event.setCanceled(true);
        }
    }

    private static boolean refuses(LivingEntity mob, @Nullable LivingEntity target) {
        if (!(target instanceof Player player) || !wearsTalisman(player)) {
            return false;
        }
        return isDissolved(player) || mob.getLastHurtByMob() != player;
    }

    /** Dissolving: every mob that was targeting the player lets go. */
    private static void dropTargets(Player player) {
        for (Mob mob : player.level().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(48),
                m -> m.getTarget() == player && !exempt(m))) {
            mob.setTarget(null);
            mob.getBrain().eraseMemory(MemoryModuleType.ATTACK_TARGET);
            mob.getBrain().eraseMemory(MemoryModuleType.ANGRY_AT);
        }
    }

    /** Revealed in the air: drop straight down to the landing spot (if any) with a stream of souls, no fall damage. */
    private static void land(Player player) {
        Vec3 from = player.position();
        DissolvedLanding.find(player).ifPresent(to -> {
            player.teleportTo(to.x, to.y, to.z);
            if (player.level() instanceof ServerLevel level) {
                double step = Math.max(0.5, (from.y - to.y) / 40);
                for (double y = from.y; y > to.y; y -= step) {
                    level.sendParticles(ParticleTypes.SCULK_SOUL, from.x, y + 1, from.z, 0, 0, -1, 0, 0.6);
                }
            }
        });
        player.resetFallDistance();
    }

    /** The one place that computes the client-visible state. */
    public static PlayerStatePayload state(Player player) {
        return new PlayerStatePayload(player.getId(), isDissolved(player));
    }

    /** Sends the player's state to the player and to everyone tracking them. */
    public static void broadcastState(ServerPlayer player) {
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(player, state(player));
    }

    /**
     * Fly speed and {@code abilities.flying} are saved with the player, the flight modifier is not: a player who logs in
     * without Dissolution (talisman lost offline, a crash while dissolved) gets the default speed and, with no other
     * flight source, stops flying.
     */
    public static void onLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (!isDissolved(player)) {
            if (player.getAbilities().getFlyingSpeed() == FLY_SPEED) {
                player.getAbilities().setFlyingSpeed(DEFAULT_FLY_SPEED);
            }
            if (!player.mayFly()) {
                player.getAbilities().flying = false;
            }
            player.onUpdateAbilities();
        }
        broadcastState(player);
    }

    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            broadcastState(player);
        }
    }

    public static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            broadcastState(player);
        }
    }

    public static void onStartTracking(PlayerEvent.StartTracking event) {
        if (event.getTarget() instanceof Player target && event.getEntity() instanceof ServerPlayer tracker) {
            PacketDistributor.sendToPlayer(tracker, state(target));
        }
    }

    /** Scales the whole pool down to the cap; the modifier is recomputed when other mana bonuses change. */
    private static void capMana(AttributeInstance maxMana) {
        AttributeModifier current = maxMana.getModifier(MANA_CAP_ID);
        double uncapped = current == null ? maxMana.getValue() : maxMana.getValue() / (1 + current.amount());
        double amount = uncapped > MANA_CAP ? MANA_CAP / uncapped - 1 : 0;
        if (current != null && Math.abs(current.amount() - amount) < 1e-9) {
            return;
        }
        maxMana.removeModifier(MANA_CAP_ID);
        if (amount < 0) {
            maxMana.addTransientModifier(new AttributeModifier(MANA_CAP_ID, amount, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        }
    }

    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (event.getEntity().level().isClientSide) {
            return;
        }
        if (event.getEntity() instanceof Player victim && isDissolved(victim) && !event.getSource().is(PIERCES)) {
            event.setCanceled(true);
            return;
        }
        Player attacker = attributedPlayer(event.getSource());
        if (attacker != null && attacker != event.getEntity()) {
            reveal(attacker);
        }
    }

    /** The player behind a damage source: directly, or as the summoner or owner of the attacking creature. */
    @Nullable
    public static Player attributedPlayer(DamageSource source) {
        return attributedPlayer(source.getEntity());
    }

    /** The player behind an entity: itself, or the summoner or owner of a creature. */
    @Nullable
    public static Player attributedPlayer(@Nullable Entity entity) {
        if (entity instanceof IMagicSummon summon) {
            entity = summon.getSummoner();
        } else if (entity instanceof OwnableEntity pet) {
            entity = pet.getOwner();
        }
        return entity instanceof Player player ? player : null;
    }

    /** Damage over time: inflicting a harmful effect on another creature reveals the player for as long as it lasts. */
    public static void onEffectAdded(MobEffectEvent.Added event) {
        MobEffectInstance effect = event.getEffectInstance();
        if (event.getEntity().level().isClientSide || effect.getEffect().value().getCategory() != MobEffectCategory.HARMFUL) {
            return;
        }
        Player player = attributedPlayer(event.getEffectSource());
        if (player != null && player != event.getEntity()) {
            long until = player.level().getGameTime() + Math.max(REVEAL_TICKS, effect.isInfiniteDuration() ? REVEAL_TICKS : effect.getDuration());
            player.setData(AddonAttachments.REVEALED_UNTIL, Math.max(player.getData(AddonAttachments.REVEALED_UNTIL), until));
        }
    }

    public static void onSpellCast(SpellOnCastEvent event) {
        if (!event.getEntity().level().isClientSide) {
            reveal(event.getEntity());
        }
    }
}
