package dev.echoofthedeep.gametest;

import dev.echoofthedeep.EchoOfTheDeep;
import dev.echoofthedeep.deep.Dissolution;
import net.minecraft.nbt.CompoundTag;
import dev.echoofthedeep.registry.AddonAttachments;
import dev.echoofthedeep.registry.AddonItems;
import net.neoforged.neoforge.common.NeoForgeMod;
import io.redspace.ironsspellbooks.api.events.SpellOnCastEvent;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.registry.AttributeRegistry;
import io.redspace.ironsspellbooks.api.registry.SchoolRegistry;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.function.Function;

@GameTestHolder(EchoOfTheDeep.MODID)
@PrefixGameTestTemplate(false)
public class DissolutionGameTests {

    private static ServerPlayer dissolved(GameTestHelper helper) {
        ServerPlayer p = TestSupport.fakePlayer(helper);
        p.getAttribute(AttributeRegistry.MAX_MANA).setBaseValue(1000); // above the cap, so capping shows
        TestSupport.equipTalisman(p);
        helper.assertTrue(Dissolution.isDissolved(p), "setup: dissolved");
        return p;
    }

    private static boolean takesDamage(ServerPlayer p, DamageSource source) {
        p.setHealth(p.getMaxHealth());
        TestSupport.hurt(p, source, 4);
        return p.getHealth() < p.getMaxHealth();
    }

    @GameTest(template = TestSupport.FLOOR)
    public static void dissolvedIgnoresDamage(GameTestHelper helper) {
        ServerPlayer p = dissolved(helper);
        Zombie zombie = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 3, 2, 3);
        helper.assertFalse(takesDamage(p, p.damageSources().generic()), "generic");
        helper.assertFalse(takesDamage(p, p.damageSources().mobAttack(zombie)), "mob");
        helper.assertFalse(takesDamage(p, p.damageSources().magic()), "magic");
        helper.assertFalse(takesDamage(p, p.damageSources().fall()), "fall");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR)
    public static void dissolvedStillDiesToVoidKillStarve(GameTestHelper helper) {
        ServerPlayer p = dissolved(helper);
        for (Function<ServerPlayer, DamageSource> source : List.<Function<ServerPlayer, DamageSource>>of(
                q -> q.damageSources().fellOutOfWorld(), q -> q.damageSources().genericKill(), q -> q.damageSources().starve())) {
            helper.assertTrue(takesDamage(p, source.apply(p)), "pierces: " + source.apply(p).getMsgId());
        }
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR)
    public static void dissolvedManaCapped(GameTestHelper helper) {
        ServerPlayer p = TestSupport.fakePlayer(helper);
        double regen = p.getAttributeValue(AttributeRegistry.MANA_REGEN);
        p.getAttribute(AttributeRegistry.MAX_MANA).setBaseValue(1000);
        TestSupport.equipTalisman(p);
        MagicData.getPlayerMagicData(p).setMana(1000);
        TestSupport.tick(p, 2);
        helper.assertTrue(Math.abs(p.getAttributeValue(AttributeRegistry.MAX_MANA) - 400) < 1e-6, "max mana " + p.getAttributeValue(AttributeRegistry.MAX_MANA));
        helper.assertTrue(MagicData.getPlayerMagicData(p).getMana() <= 400, "mana " + MagicData.getPlayerMagicData(p).getMana());
        helper.assertTrue(Math.abs(p.getAttributeValue(AttributeRegistry.MANA_REGEN) - regen * 0.5) < 1e-6, "regen halved");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR)
    public static void attackReveals(GameTestHelper helper) {
        ServerPlayer p = dissolved(helper);
        Zombie zombie = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 3, 2, 3);
        TestSupport.hurt(zombie, p.damageSources().playerAttack(p), 1);
        helper.assertFalse(Dissolution.isDissolved(p), "revealed by the hit");
        helper.assertTrue(takesDamage(p, p.damageSources().generic()), "mortal while revealed");
        helper.runAfterDelay(Dissolution.REVEAL_TICKS + 1, () -> {
            helper.assertTrue(Dissolution.isDissolved(p), "dissolved again");
            helper.succeed();
        });
    }

    @GameTest(template = TestSupport.FLOOR)
    public static void petAttackReveals(GameTestHelper helper) {
        ServerPlayer p = dissolved(helper);
        Wolf wolf = helper.spawnWithNoFreeWill(EntityType.WOLF, 1, 2, 1);
        wolf.tame(p);
        Zombie zombie = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 3, 2, 3);
        TestSupport.hurt(zombie, p.damageSources().mobAttack(wolf), 1);
        helper.assertFalse(Dissolution.isDissolved(p), "revealed by the pet");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR)
    public static void anyCastReveals(GameTestHelper helper) {
        ServerPlayer p = dissolved(helper);
        NeoForge.EVENT_BUS.post(new SpellOnCastEvent(p, SpellRegistry.FIREBALL_SPELL.get().getSpellId(), 1, 60, SchoolRegistry.FIRE.get(), CastSource.SPELLBOOK));
        helper.assertFalse(Dissolution.isDissolved(p), "a cast reveals");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR)
    public static void talismanAloneDissolves(GameTestHelper helper) {
        ServerPlayer p = TestSupport.fakePlayer(helper);
        TestSupport.equipTalisman(p);
        helper.assertTrue(Dissolution.isDissolved(p), "the talisman alone dissolves");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR)
    public static void talismanInInventoryDoesNothing(GameTestHelper helper) {
        ServerPlayer p = TestSupport.fakePlayer(helper);
        p.getInventory().setItem(0, new ItemStack(AddonItems.ECHO_AMULET.get()));
        TestSupport.tick(p, 1);
        helper.assertFalse(Dissolution.isDissolved(p), "carried, not worn");
        helper.assertFalse(p.getAttribute(NeoForgeMod.CREATIVE_FLIGHT).hasModifier(Dissolution.FLIGHT_ID), "no flight");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR)
    public static void revealNeverShortens(GameTestHelper helper) {
        ServerPlayer p = dissolved(helper);
        long now = p.level().getGameTime();
        p.setData(AddonAttachments.REVEALED_UNTIL, now + 600);
        Dissolution.reveal(p);
        helper.assertTrue(p.getData(AddonAttachments.REVEALED_UNTIL) == now + 600, "a long reveal is kept");
        p.setData(AddonAttachments.REVEALED_UNTIL, now + 10);
        Dissolution.reveal(p);
        helper.assertTrue(p.getData(AddonAttachments.REVEALED_UNTIL) == now + Dissolution.REVEAL_TICKS, "a short one restarts");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR)
    public static void revealSurvivesRelog(GameTestHelper helper) {
        ServerPlayer p = dissolved(helper);
        Dissolution.reveal(p);
        long until = p.getData(AddonAttachments.REVEALED_UNTIL);
        ServerPlayer loaded = TestSupport.fakePlayer(helper);
        loaded.load(p.saveWithoutId(new CompoundTag()));
        helper.assertTrue(loaded.getData(AddonAttachments.REVEALED_UNTIL) == until,
                "saved reveal: " + loaded.getData(AddonAttachments.REVEALED_UNTIL));
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR)
    public static void revealGivesFullMana(GameTestHelper helper) {
        ServerPlayer p = dissolved(helper);
        TestSupport.tick(p, 1);
        helper.assertTrue(p.getAttribute(AttributeRegistry.MAX_MANA).hasModifier(Dissolution.MANA_CAP_ID), "setup: capped");
        Dissolution.reveal(p);
        TestSupport.tick(p, 1);
        helper.assertFalse(p.getAttribute(AttributeRegistry.MAX_MANA).hasModifier(Dissolution.MANA_CAP_ID), "cap lifted");
        helper.assertFalse(p.getAttribute(AttributeRegistry.MANA_REGEN).hasModifier(Dissolution.REGEN_ID), "regen restored");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR)
    public static void endsWhenTalismanRemoved(GameTestHelper helper) {
        ServerPlayer p = dissolved(helper);
        TestSupport.tick(p, 1);
        TestSupport.equipCurio(p, "necklace", ItemStack.EMPTY);
        TestSupport.tick(p, 1);
        helper.assertFalse(Dissolution.isDissolved(p), "no amulet, no dissolution");
        helper.assertFalse(p.getAttribute(AttributeRegistry.MAX_MANA).hasModifier(Dissolution.MANA_CAP_ID), "cap gone");
        helper.assertFalse(p.getAttribute(AttributeRegistry.MANA_REGEN).hasModifier(Dissolution.REGEN_ID), "regen restored");
        helper.assertFalse(p.getAttribute(NeoForgeMod.CREATIVE_FLIGHT).hasModifier(Dissolution.FLIGHT_ID), "flight gone");
        helper.assertTrue(takesDamage(p, p.damageSources().generic()), "mortal again");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR)
    public static void capModifierIsTransient(GameTestHelper helper) {
        ServerPlayer p = dissolved(helper);
        TestSupport.tick(p, 1);
        helper.assertTrue(p.getAttribute(AttributeRegistry.MAX_MANA).hasModifier(Dissolution.MANA_CAP_ID), "setup: capped");
        helper.assertFalse(p.getAttribute(AttributeRegistry.MAX_MANA).save().toString().contains("dissolution_cap"), "not saved");
        helper.assertFalse(p.getAttribute(AttributeRegistry.MANA_REGEN).save().toString().contains("dissolution_regen"), "not saved");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR)
    public static void harmfulEffectReveals(GameTestHelper helper) {
        ServerPlayer p = dissolved(helper);
        var pig = helper.spawnWithNoFreeWill(EntityType.PIG, 3, 2, 3);
        pig.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 200), p);
        helper.assertTrue(Dissolution.isDissolved(p), "a beneficial effect does not reveal");
        pig.addEffect(new MobEffectInstance(MobEffects.POISON, 200), p);
        helper.assertFalse(Dissolution.isDissolved(p), "poisoning reveals");
        helper.runAfterDelay(Dissolution.REVEAL_TICKS + 20, () -> {
            helper.assertFalse(Dissolution.isDissolved(p), "revealed while the poison lasts");
            helper.succeed();
        });
    }

    @GameTest(template = TestSupport.FLOOR)
    public static void dissolvedPlayerIsNotTargeted(GameTestHelper helper) {
        ServerPlayer p = dissolved(helper);
        Zombie zombie = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 3, 2, 3);
        zombie.setTarget(p);
        helper.assertTrue(zombie.getTarget() == null, "a dissolved player is not targeted");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR)
    public static void revealedPlayerTargetedOnlyByMobHeHit(GameTestHelper helper) {
        ServerPlayer p = dissolved(helper);
        Dissolution.reveal(p);
        Zombie a = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 3, 2, 3);
        Zombie b = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 4, 2, 3);
        a.setLastHurtByMob(p);
        a.setTarget(p);
        b.setTarget(p);
        helper.assertTrue(a.getTarget() == p, "the mob he hit targets him");
        helper.assertTrue(b.getTarget() == null, "another mob ignores him");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR)
    public static void wardenStillTargetsDissolved(GameTestHelper helper) {
        ServerPlayer p = dissolved(helper);
        var warden = helper.spawnWithNoFreeWill(EntityType.WARDEN, 3, 2, 3);
        var event = new net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent(warden, p,
                net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent.LivingTargetType.BEHAVIOR_TARGET);
        Dissolution.onChangeTarget(event);
        helper.assertFalse(event.isCanceled(), "the Warden is not fooled");
        helper.assertTrue(event.getNewAboutToBeSetTarget() == p, "and is not redirected");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR)
    public static void dissolvingDropsExistingTargets(GameTestHelper helper) {
        ServerPlayer p = dissolved(helper);
        Dissolution.reveal(p);
        Zombie zombie = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 3, 2, 3);
        zombie.setLastHurtByMob(p);
        zombie.setTarget(p);
        zombie.getBrain().setMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.ATTACK_TARGET, p);
        helper.assertTrue(zombie.getTarget() == p, "setup: targeted while revealed");
        TestSupport.tick(p, 1);
        helper.runAfterDelay(Dissolution.REVEAL_TICKS + 1, () -> {
            TestSupport.tick(p, 1);
            helper.assertTrue(zombie.getTarget() == null, "target dropped");
            helper.assertFalse(zombie.getBrain().hasMemoryValue(net.minecraft.world.entity.ai.memory.MemoryModuleType.ATTACK_TARGET), "memory dropped");
            helper.succeed();
        });
    }

    @GameTest(template = TestSupport.FLOOR)
    public static void dissolvedPlayerIsNotPushable(GameTestHelper helper) {
        ServerPlayer p = dissolved(helper);
        TestSupport.tick(p, 1); // the push checks read the state of the last tick
        helper.assertFalse(p.isPushable(), "not pushable while dissolved");
        Dissolution.reveal(p);
        TestSupport.tick(p, 1);
        helper.assertTrue(p.isPushable(), "pushable while revealed");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR)
    public static void stateMatchesServer(GameTestHelper helper) {
        ServerPlayer p = dissolved(helper);
        helper.assertTrue(Dissolution.state(p).dissolved() == Dissolution.isDissolved(p), "dissolved state");
        Dissolution.reveal(p);
        helper.assertTrue(Dissolution.state(p).dissolved() == Dissolution.isDissolved(p), "revealed state");
        helper.succeed();
    }
}
