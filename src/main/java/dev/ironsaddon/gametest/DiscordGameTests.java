package dev.ironsaddon.gametest;

import dev.ironsaddon.IronsAddon;
import dev.ironsaddon.discord.Madness;
import dev.ironsaddon.mixin.MeleeAttackGoalAccessor;
import dev.ironsaddon.registry.AddonAttachments;
import dev.ironsaddon.registry.AddonEffects;
import dev.ironsaddon.registry.AddonSpells;
import dev.ironsaddon.spells.AbyssalDiscordSpell;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.monster.ZombifiedPiglin;
import net.minecraft.world.entity.monster.hoglin.Hoglin;
import net.minecraft.world.entity.projectile.Arrow;

import java.util.List;

@GameTestHolder(IronsAddon.MODID)
@PrefixGameTestTemplate(false)
public class DiscordGameTests {
    private static ServerPlayer caster(GameTestHelper helper) {
        ServerPlayer p = TestSupport.fakePlayer(helper);
        MagicData.getPlayerMagicData(p).setMana(100);
        return p;
    }

    private static AbyssalDiscordSpell spell() {
        return AddonSpells.ABYSSAL_DISCORD.get();
    }

    /** What a real instant cast runs: the pre-cast check, then the cast itself (mana, onCast, cooldown). */
    private static boolean cast(ServerPlayer p, int level) {
        MagicData data = MagicData.getPlayerMagicData(p);
        if (!spell().checkPreCastConditions(p.level(), level, p, data)) {
            return false;
        }
        spell().castSpell(p.level(), level, p, CastSource.SPELLBOOK, true);
        return true;
    }

    private static <T extends Mob> T mob(GameTestHelper helper, EntityType<T> type, double x, double z) {
        T mob = helper.spawn(type, new Vec3(x, 2, z));
        mob.setPersistenceRequired();
        if (mob instanceof Zombie) {
            mob.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET)); // no burning in daylight
        }
        return mob;
    }

    private static Zombie zombie(GameTestHelper helper, double x, double z) {
        return mob(helper, EntityType.ZOMBIE, x, z);
    }

    private static Wolf pet(GameTestHelper helper, ServerPlayer owner, double x, double z) {
        Wolf wolf = mob(helper, EntityType.WOLF, x, z);
        wolf.tame(owner);
        wolf.setOrderedToSit(true);
        return wolf;
    }

    private static boolean mad(LivingEntity entity) {
        return entity.hasEffect(AddonEffects.MADNESS);
    }

    @GameTest(template = TestSupport.FLOOR, batch = "discord_discordMaddensCrowd")
    public static void discordMaddensCrowd(GameTestHelper helper) {
        ServerPlayer p = caster(helper);
        List<Zombie> zombies = List.of(zombie(helper, 4.5, 0.5), zombie(helper, 4.5, 4.5), zombie(helper, 0.5, 4.5));
        Cow cow = mob(helper, EntityType.COW, 2.5, 2.5);
        zombies.forEach(z -> z.setTarget(p));
        helper.assertTrue(cast(p, 1), "cast accepted");
        for (Zombie z : zombies) {
            helper.assertTrue(mad(z), "zombie mad");
            helper.assertTrue(z.getTarget() == null, "zombie target cleared, was " + z.getTarget());
        }
        helper.assertTrue(mad(cow), "cow mad");
        MobEffectInstance madness = cow.getEffect(AddonEffects.MADNESS);
        helper.assertTrue(madness.getDuration() == AbyssalDiscordSpell.durationTicks(1), "8 s at level 1: " + madness.getDuration());
        helper.assertTrue(AbyssalDiscordSpell.radius(1) == 8 && AbyssalDiscordSpell.radius(3) == 12, "radius 8..12");
        helper.assertTrue(AbyssalDiscordSpell.durationTicks(2) == 220 && AbyssalDiscordSpell.durationTicks(3) == 280, "11/14 s");
        helper.assertTrue(Madness.speedBonus(1) == 0.20 && Madness.speedBonus(2) == 0.25 && Madness.speedBonus(3) == 0.35, "speed bonus");
        helper.assertTrue(Madness.burstRadius(1) == 3.5 && Madness.burstRadius(3) == 5.5, "burst radius");
        helper.assertTrue(Math.abs(Madness.burstDamage(2, 500, 1) - 20) < 1e-4, "burst capped at 20");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, batch = "discord_maddenedFightEachOther")
    public static void maddenedFightEachOther(GameTestHelper helper) {
        ServerPlayer p = caster(helper);
        List<Zombie> zombies = List.of(zombie(helper, 4.5, 0.5), zombie(helper, 4.5, 4.5), zombie(helper, 0.5, 4.5));
        helper.assertTrue(cast(p, 1), "cast accepted");
        helper.runAfterDelay(40, () -> {
            for (Zombie z : zombies) {
                helper.assertTrue(z.getTarget() instanceof Zombie other && other != z, "targets another zombie: " + z.getTarget());
            }
            helper.succeed();
        });
    }

    @GameTest(template = TestSupport.FLOOR, timeoutTicks = 120, batch = "discord_madnessNeverTargetsCasterAllies")
    public static void madnessNeverTargetsCasterAllies(GameTestHelper helper) {
        ServerPlayer p = caster(helper);
        Wolf wolf = pet(helper, p, 2.5, 0.5);
        List<Zombie> zombies = List.of(zombie(helper, 4.5, 2.5), zombie(helper, 2.5, 4.5));
        helper.assertTrue(cast(p, 1), "cast accepted");
        helper.assertTrue(!mad(wolf), "own pet spared");
        TestSupport.hurt(zombies.get(0), wolf.damageSources().mobAttack(wolf), 1); // the wolf hits a mad zombie
        zombies.get(1).setTarget(wolf);
        zombies.get(1).setTarget(p);
        helper.onEachTick(() -> {
            for (Zombie z : zombies) {
                helper.assertTrue(z.getTarget() != wolf && z.getTarget() != p, "targets the caster or the wolf: " + z.getTarget());
            }
        });
        helper.runAfterDelay(60, helper::succeed);
    }

    @GameTest(template = TestSupport.FLOOR, batch = "discord_provocationTurnsOnCaster")
    public static void provocationTurnsOnCaster(GameTestHelper helper) {
        ServerPlayer p = caster(helper);
        Zombie zombie = zombie(helper, 2.5, 2.5);
        helper.assertTrue(cast(p, 1), "cast accepted");
        helper.assertTrue(mad(zombie), "zombie mad");
        TestSupport.hurt(zombie, p.damageSources().playerAttack(p), 1);
        helper.assertTrue(!mad(zombie), "madness removed by the caster's hit");
        helper.assertTrue(zombie.getTarget() == p, "turns on the caster: " + zombie.getTarget());
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, batch = "discord_madnessBurst")
    public static void madnessBurst(GameTestHelper helper) {
        ServerPlayer p = caster(helper);
        Zombie dying = zombie(helper, 2.5, 2.5);
        Zombie near = zombie(helper, 4.5, 2.5);
        Wolf wolf = pet(helper, p, 2.5, 4.5);
        helper.assertTrue(Madness.apply(dying, p, 1, 0, 160), "maddened");
        float wolfHealth = wolf.getHealth();
        float nearHealth = near.getHealth();
        dying.kill();
        float expected = Math.min(20, 4 + 2.4f);
        float taken = nearHealth - near.getHealth();
        helper.assertTrue(Math.abs(taken - expected) <= 0.5, "burst damage " + taken + ", expected " + expected);
        helper.assertTrue(wolf.getHealth() == wolfHealth, "the caster's wolf is spared");
        helper.assertTrue(p.getHealth() == p.getMaxHealth(), "the caster is spared");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, batch = "discord_chainInfectionOneJump")
    public static void chainInfectionOneJump(GameTestHelper helper) {
        ServerPlayer p = caster(helper);
        Zombie first = zombie(helper, 0.5, 4.5);
        Zombie second = zombie(helper, 2.5, 4.5);
        helper.assertTrue(Madness.apply(first, p, 1, 0, 160), "maddened");
        first.kill();
        helper.assertTrue(mad(second), "infected by the burst");
        helper.assertTrue(second.getEffect(AddonEffects.MADNESS).getDuration() == 80, "4 s: " + second.getEffect(AddonEffects.MADNESS).getDuration());
        helper.assertTrue(second.getData(AddonAttachments.MADNESS_GEN) == 1, "generation 1");
        Zombie third = zombie(helper, 4.5, 4.5);
        second.kill();
        helper.assertTrue(third.getHealth() < third.getMaxHealth(), "the gen-1 burst still hurts");
        helper.assertTrue(!mad(third), "the gen-1 burst does not infect");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, batch = "discord_discordIgnoresBosses")
    public static void discordIgnoresBosses(GameTestHelper helper) {
        ServerPlayer p = caster(helper);
        Warden warden = mob(helper, EntityType.WARDEN, 3.5, 3.5);
        helper.assertTrue(Madness.immune(warden, p), "a boss is immune");
        helper.assertTrue(cast(p, 1), "cast accepted");
        helper.assertTrue(!mad(warden), "the warden gets nothing");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, batch = "discord_discordDarkensOtherPlayers")
    public static void discordDarkensOtherPlayers(GameTestHelper helper) {
        ServerPlayer p = caster(helper);
        ServerPlayer other = TestSupport.fakePlayer(helper);
        Vec3 at = helper.absoluteVec(new Vec3(3.5, 2, 3.5));
        other.moveTo(at.x, at.y, at.z, 0, 0);
        helper.assertTrue(cast(p, 1), "cast accepted");
        MobEffectInstance darkness = other.getEffect(MobEffects.DARKNESS);
        helper.assertTrue(darkness != null && darkness.getDuration() == 60, "Darkness 3 s: " + darkness);
        helper.assertTrue(!mad(other), "no madness for players");
        helper.assertTrue(!p.hasEffect(MobEffects.DARKNESS), "the caster is not darkened");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, timeoutTicks = 200, batch = "discord_madCreeperNoBlockDamage")
    public static void madCreeperNoBlockDamage(GameTestHelper helper) {
        ServerPlayer p = caster(helper);
        for (int x = 0; x < 5; x++) {
            for (int z = 0; z < 5; z++) {
                helper.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
            }
        }
        Creeper creeper = mob(helper, EntityType.CREEPER, 2.5, 4.5);
        Zombie zombie = zombie(helper, 4.5, 4.5);
        helper.assertTrue(Madness.apply(creeper, p, 1, 0, 160) && Madness.apply(zombie, p, 1, 0, 160), "maddened");
        helper.succeedWhen(() -> {
            helper.assertTrue(creeper.isRemoved(), "creeper exploded");
            for (int x = 0; x < 5; x++) {
                for (int z = 0; z < 5; z++) {
                    helper.assertBlockPresent(Blocks.STONE, new BlockPos(x, 1, z));
                }
            }
            helper.assertTrue(p.getHealth() == p.getMaxHealth(), "the caster is spared");
        });
    }

    @GameTest(template = TestSupport.FLOOR, timeoutTicks = 200, batch = "discord_madMeleeFaster")
    public static void madMeleeFaster(GameTestHelper helper) {
        ServerPlayer p = caster(helper);
        List<Zombie> zombies = List.of(zombie(helper, 3.5, 3.5), zombie(helper, 4.5, 4.5));
        for (Zombie z : zombies) {
            helper.assertTrue(Madness.apply(z, p, 1, 0, 200), "maddened");
        }
        // The cooldown seen right after the first hit (the tick it landed), before it counts down further.
        int[] firstCooldown = {Integer.MIN_VALUE};
        helper.onEachTick(() -> {
            if (firstCooldown[0] != Integer.MIN_VALUE) {
                return;
            }
            for (Zombie z : zombies) {
                if (z.getLastHurtMob() != null) {
                    firstCooldown[0] = Madness.meleeGoal(z).map(g -> ((MeleeAttackGoalAccessor) g).irons_addon$getTicksUntilNextAttack()).orElse(-1);
                    return;
                }
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(firstCooldown[0] != Integer.MIN_VALUE, "no hit yet");
            helper.assertTrue(firstCooldown[0] >= 0 && firstCooldown[0] <= 20 / 1.2, "cooldown after the hit " + firstCooldown[0]);
        });
    }

    // ---- Fix round 1 ----

    /** I1: neither a chain-infected mob nor a healthy neutral mob hit by a burst turns on the caster, also after Madness. */
    @GameTest(template = TestSupport.FLOOR, timeoutTicks = 200, batch = "discord_burstVictimsSpareCaster")
    public static void burstVictimsSpareCaster(GameTestHelper helper) {
        ServerPlayer p = caster(helper);
        Zombie first = zombie(helper, 0.5, 4.5);
        ZombifiedPiglin infected = mob(helper, EntityType.ZOMBIFIED_PIGLIN, 2.5, 4.5);
        ZombifiedPiglin healthy = mob(helper, EntityType.ZOMBIFIED_PIGLIN, 4.5, 0.5);
        Zombie genOne = zombie(helper, 4.5, 2.5);
        // Hurt only after the mobs have ticked: a hit on tick 0 has timestamp 0, which HurtByTargetGoal ignores.
        // All callbacks are registered up front: adding tick tasks from inside one can re-run it.
        boolean[] armed = {false};
        helper.runAfterDelay(5, () -> {
            helper.assertTrue(Madness.apply(first, p, 1, 0, 160), "maddened");
            first.kill(); // gen-0 burst: infects for 80 ticks
            helper.assertTrue(mad(infected) && infected.getData(AddonAttachments.MADNESS_GEN) == 1, "chain-infected");
            helper.assertTrue(Madness.apply(genOne, p, 1, 1, 160), "maddened gen 1");
            genOne.kill(); // gen-1 burst: damages, does not infect
            helper.assertTrue(!mad(healthy) && healthy.getHealth() < healthy.getMaxHealth(), "healthy neutral mob hit by the burst");
            armed[0] = true;
        });
        helper.onEachTick(() -> {
            if (armed[0]) {
                helper.assertTrue(infected.getTarget() != p, "the chain-infected mob turned on the caster");
                helper.assertTrue(healthy.getTarget() != p, "the healthy neutral mob turned on the caster");
                helper.assertTrue(!healthy.isAngryAt(p) && !infected.isAngryAt(p), "angry at the caster");
            }
        });
        helper.runAfterDelay(125, () -> {
            helper.assertTrue(!mad(infected), "Madness ended within the test");
            helper.succeed();
        });
    }

    /** I2: a mad brain melee mob (hoglin, 40-tick cooldown) gets a shorter ATTACK_COOLING_DOWN. */
    @GameTest(template = TestSupport.FLOOR, timeoutTicks = 200, batch = "discord_brainMeleeFaster")
    public static void brainMeleeFaster(GameTestHelper helper) {
        ServerPlayer p = caster(helper);
        List<Hoglin> hoglins = List.of(mob(helper, EntityType.HOGLIN, 1.5, 2.5), mob(helper, EntityType.HOGLIN, 3.5, 2.5));
        for (Hoglin h : hoglins) {
            h.setImmuneToZombification(true);
            helper.assertTrue(Madness.apply(h, p, 1, 0, 200), "maddened");
        }
        // A fresh ATTACK_COOLING_DOWN (40 ticks for an adult hoglin) is read one tick after it was set:
        // 39 left unscaled, about 40 / 1.2 - 1 with the bonus. Expiry and re-attack happen inside one brain tick,
        // so the memory never visibly disappears while the fight goes on; a rise in the remaining time marks a new attack.
        long[] prev = {-1, -1};
        boolean[] fresh = {false, false};
        List<Long> afterOneTick = new java.util.ArrayList<>();
        helper.onEachTick(() -> {
            for (int i = 0; i < 2; i++) {
                var brain = hoglins.get(i).getBrain();
                long left = brain.hasMemoryValue(MemoryModuleType.ATTACK_COOLING_DOWN) ? brain.getTimeUntilExpiry(MemoryModuleType.ATTACK_COOLING_DOWN) : -1;
                if (fresh[i] && left >= 0) {
                    afterOneTick.add(left);
                }
                fresh[i] = left > prev[i];
                prev[i] = left;
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(afterOneTick.size() >= 2, "fewer than two attacks yet");
            helper.assertTrue(afterOneTick.stream().allMatch(l -> l <= 40 / 1.2), "cooldowns left one tick after an attack: " + afterOneTick);
        });
    }

    /** M2: indirect damage from the caster (spell AoE, a non-projectile go-between) keeps Madness; an own arrow provokes. */
    @GameTest(template = TestSupport.FLOOR, batch = "discord_provocationOnlyDirect")
    public static void provocationOnlyDirect(GameTestHelper helper) {
        ServerPlayer p = caster(helper);
        Zombie zombie = zombie(helper, 2.5, 2.5);
        Zombie other = zombie(helper, 4.5, 4.5);
        helper.assertTrue(Madness.apply(zombie, p, 1, 0, 160) && Madness.apply(other, p, 1, 0, 160), "maddened");
        TestSupport.hurt(zombie, SpellRegistry.FIREBALL_SPELL.get().getDamageSource(p), 1);
        helper.assertTrue(mad(zombie), "spell damage from the caster does not provoke");
        TestSupport.hurt(zombie, p.damageSources().indirectMagic(other, p), 1);
        helper.assertTrue(mad(zombie), "indirect damage from the caster does not provoke");
        Arrow arrow = new Arrow(EntityType.ARROW, helper.getLevel());
        arrow.setOwner(p);
        TestSupport.hurt(zombie, p.damageSources().arrow(arrow, p), 1);
        helper.assertTrue(!mad(zombie), "the caster's own arrow provokes");
        helper.assertTrue(zombie.getTarget() == p, "turns on the caster: " + zombie.getTarget());
        helper.succeed();
    }
}
