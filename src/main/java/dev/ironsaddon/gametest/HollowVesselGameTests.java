package dev.ironsaddon.gametest;

import dev.ironsaddon.IronsAddon;
import dev.ironsaddon.deep.Dissolution;
import dev.ironsaddon.entity.HollowVesselEntity;
import dev.ironsaddon.registry.AddonSpells;
import dev.ironsaddon.spells.HollowVesselSpell;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

@GameTestHolder(IronsAddon.MODID)
@PrefixGameTestTemplate(false)
public class HollowVesselGameTests {

    private static void cast(ServerPlayer p, int level) {
        AddonSpells.HOLLOW_VESSEL.get().onCast(p.level(), level, p, CastSource.SPELLBOOK, MagicData.getPlayerMagicData(p));
    }

    private static List<HollowVesselEntity> vessels(GameTestHelper helper) {
        return helper.getLevel().getEntitiesOfClass(HollowVesselEntity.class, helper.getBounds().inflate(2));
    }

    private static HollowVesselEntity onlyVessel(GameTestHelper helper) {
        List<HollowVesselEntity> all = vessels(helper);
        helper.assertTrue(all.size() == 1, "expected one vessel, found " + all.size());
        return all.get(0);
    }

    private static void moveTo(GameTestHelper helper, ServerPlayer p, double x, double z) {
        Vec3 pos = helper.absoluteVec(new Vec3(x, 2, z));
        p.moveTo(pos.x, pos.y, pos.z);
    }

    @GameTest(template = TestSupport.FLOOR, batch = "vessel_vesselStatsByLevel")
    public static void vesselStatsByLevel(GameTestHelper helper) {
        helper.assertTrue(HollowVesselSpell.health(1) == 20 && HollowVesselSpell.health(2) == 40 && HollowVesselSpell.health(3) == 60, "health 20/40/60");
        helper.assertTrue(HollowVesselSpell.lifetimeTicks(1) == 160 && HollowVesselSpell.lifetimeTicks(2) == 240 && HollowVesselSpell.lifetimeTicks(3) == 320, "lifetime 8/12/16 s");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, batch = "vessel_vesselTakesAggro")
    public static void vesselTakesAggro(GameTestHelper helper) {
        ServerPlayer p = TestSupport.fakePlayer(helper);
        Zombie zombie = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 4, 2, 4);
        zombie.setTarget(p);
        cast(p, 1);
        HollowVesselEntity vessel = onlyVessel(helper);
        helper.assertTrue(vessel.getHealth() == 20, "level 1 health");
        helper.runAfterDelay(11, () -> {
            helper.assertTrue(zombie.getTarget() == vessel, "zombie turned on the vessel, target " + zombie.getTarget());
            zombie.setTarget(p);
            helper.assertTrue(zombie.getTarget() == vessel, "retargeting the owner goes to the vessel");
            helper.succeed();
        });
    }

    @GameTest(template = TestSupport.FLOOR, batch = "vessel_oneVesselAtATime")
    public static void oneVesselAtATime(GameTestHelper helper) {
        ServerPlayer p = TestSupport.fakePlayer(helper);
        Zombie zombie = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 2, 2, 0);
        cast(p, 1);
        cast(p, 1);
        onlyVessel(helper);
        helper.assertTrue(zombie.getHealth() == zombie.getMaxHealth(), "the replaced vessel vanishes without a burst");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, timeoutTicks = 220, batch = "vessel_vesselExplodesOnExpiry")
    public static void vesselExplodesOnExpiry(GameTestHelper helper) {
        ServerPlayer p = TestSupport.fakePlayer(helper);
        Zombie zombie = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 2, 2, 0);
        zombie.moveTo(helper.absoluteVec(new Vec3(2.5, 2, 0.5)));
        cast(p, 1);
        moveTo(helper, p, 0.5, 2.5);
        helper.runAfterDelay(HollowVesselSpell.lifetimeTicks(1) - 20, () -> helper.assertTrue(vessels(helper).size() == 1, "still there before expiry"));
        helper.runAfterDelay(HollowVesselSpell.lifetimeTicks(1) + 1, () -> {
            helper.assertTrue(vessels(helper).isEmpty(), "vessel gone");
            helper.assertTrue(zombie.getHealth() < zombie.getMaxHealth(), "zombie hurt by the burst");
            helper.assertTrue(zombie.hasEffect(MobEffects.DARKNESS), "zombie darkened");
            helper.assertTrue(p.getHealth() == p.getMaxHealth() && !p.hasEffect(MobEffects.DARKNESS), "owner untouched");
            helper.succeed();
        });
    }

    @GameTest(template = TestSupport.FLOOR, batch = "vessel_explosionScalesWithHits")
    public static void explosionScalesWithHits(GameTestHelper helper) {
        ServerPlayer p = TestSupport.fakePlayer(helper);
        Zombie first = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 2, 2, 0);
        HollowVesselEntity calm = HollowVesselEntity.create(helper.getLevel(), p, 1, 10);
        calm.explode();
        float calmDamage = first.getMaxHealth() - first.getHealth();
        first.discard();

        Zombie second = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 2, 2, 0);
        HollowVesselEntity beaten = HollowVesselEntity.create(helper.getLevel(), p, 1, 10);
        for (int i = 0; i < 5; i++) {
            TestSupport.hurt(beaten, p.damageSources().generic(), 0.01f);
        }
        helper.assertTrue(beaten.getHitsAbsorbed() == 5, "hits counted: " + beaten.getHitsAbsorbed());
        beaten.explode();
        float beatenDamage = second.getMaxHealth() - second.getHealth();
        helper.assertTrue(calmDamage > 0 && beatenDamage > calmDamage, "beaten " + beatenDamage + " > calm " + calmDamage);
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, batch = "vessel_vesselVanishesWithoutOwner")
    public static void vesselVanishesWithoutOwner(GameTestHelper helper) {
        ServerPlayer p = TestSupport.fakePlayer(helper);
        Zombie zombie = helper.spawnWithNoFreeWill(EntityType.HUSK, 2, 2, 0); // a husk: a zombie would burn in daylight
        cast(p, 1);
        onlyVessel(helper);
        p.discard();
        helper.runAfterDelay(2, () -> {
            helper.assertTrue(vessels(helper).isEmpty(), "vessel gone with its owner");
            helper.assertTrue(zombie.getHealth() == zombie.getMaxHealth(), "no burst");
            helper.succeed();
        });
    }

    @GameTest(template = TestSupport.FLOOR, batch = "vessel_vesselDoesNotRevealDissolved")
    public static void vesselDoesNotRevealDissolved(GameTestHelper helper) {
        ServerPlayer p = TestSupport.fakePlayer(helper);
        TestSupport.equipFullSet(p);
        Zombie zombie = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 2, 2, 0);
        cast(p, 1);
        onlyVessel(helper).explode();
        helper.assertTrue(zombie.getHealth() < zombie.getMaxHealth(), "setup: the burst hit");
        helper.assertTrue(Dissolution.isDissolved(p), "the vessel's burst keeps the owner dissolved");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, batch = "vessel_vesselIgnoresOwnSummons")
    public static void vesselIgnoresOwnSummons(GameTestHelper helper) {
        ServerPlayer p = TestSupport.fakePlayer(helper);
        var summon = new io.redspace.ironsspellbooks.entity.mobs.SummonedZombie(helper.getLevel(), p, false);
        summon.moveTo(helper.absoluteVec(new Vec3(3.5, 2, 3.5)));
        summon.setNoAi(true);
        helper.getLevel().addFreshEntity(summon);
        Zombie hostile = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 4, 2, 0);
        cast(p, 1);
        HollowVesselEntity vessel = onlyVessel(helper);
        helper.runAfterDelay(11, () -> {
            helper.assertTrue(hostile.getTarget() == vessel, "setup: hostiles go for the vessel");
            helper.assertFalse(summon.getTarget() == vessel, "the owner's own summon is left alone");
            helper.succeed();
        });
    }
}
