package dev.ironsaddon.gametest;

import dev.ironsaddon.IronsAddon;
import dev.ironsaddon.deep.DeepboundSet;
import dev.ironsaddon.registry.AddonEntities;
import dev.ironsaddon.registry.AddonSpells;
import dev.ironsaddon.siphon.SiphonMath;
import dev.ironsaddon.siphon.UmbralSiphonEntity;
import dev.ironsaddon.spells.UmbralSiphonSpell;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.registry.AttributeRegistry;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@GameTestHolder(IronsAddon.MODID)
@PrefixGameTestTemplate(false)
public class SiphonGameTests {
    /** A caster with room for the whole gain and no regen, so mana moves only by the cast and the payout. */
    private static ServerPlayer caster(GameTestHelper helper) {
        ServerPlayer p = TestSupport.fakePlayer(helper);
        p.getAttribute(AttributeRegistry.MAX_MANA).setBaseValue(1000);
        p.getAttribute(AttributeRegistry.MANA_REGEN).setBaseValue(0);
        MagicData.getPlayerMagicData(p).setMana(100);
        return p;
    }

    private static UmbralSiphonSpell spell() {
        return AddonSpells.UMBRAL_SIPHON.get();
    }

    private static boolean cast(ServerPlayer p, int level) {
        MagicData data = MagicData.getPlayerMagicData(p);
        if (!spell().checkPreCastConditions(p.level(), level, p, data)) {
            return false;
        }
        spell().castSpell(p.level(), level, p, CastSource.SPELLBOOK, true);
        return true;
    }

    private static List<UmbralSiphonEntity> zones(ServerPlayer p) {
        return p.level().getEntitiesOfClass(UmbralSiphonEntity.class, new AABB(p.blockPosition()).inflate(32));
    }

    /** Casts and returns the zone the cast made. */
    private static UmbralSiphonEntity castZone(GameTestHelper helper, ServerPlayer p, int level) {
        Set<UmbralSiphonEntity> before = Set.copyOf(zones(p));
        helper.assertTrue(cast(p, level), "cast accepted");
        List<UmbralSiphonEntity> made = zones(p).stream().filter(z -> !before.contains(z)).collect(Collectors.toList());
        helper.assertTrue(made.size() == 1, "one new zone, got " + made.size());
        return made.get(0);
    }

    private static void glowstone(GameTestHelper helper) {
        helper.setBlock(new BlockPos(4, 2, 4), Blocks.GLOWSTONE);
        helper.setBlock(new BlockPos(4, 2, 1), Blocks.GLOWSTONE);
        helper.setBlock(new BlockPos(1, 2, 4), Blocks.GLOWSTONE);
        helper.setBlock(new BlockPos(3, 3, 3), Blocks.GLOWSTONE);
    }

    private static float mana(ServerPlayer p) {
        return MagicData.getPlayerMagicData(p).getMana();
    }

    private static Zombie zombie(GameTestHelper helper, double x, double z) {
        Zombie zombie = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, new Vec3(x, 2, z));
        zombie.setPersistenceRequired();
        zombie.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET)); // no burning in daylight
        return zombie;
    }

    private static boolean canTarget(Mob mob, ServerPlayer p) {
        mob.setTarget(null);
        mob.setTarget(p);
        return mob.getTarget() == p;
    }

    @GameTest(template = TestSupport.FLOOR)
    public static void manaGainFormula(GameTestHelper helper) {
        helper.assertTrue(Math.abs(SiphonMath.manaGain(0, 0) - 20) < 1e-9, "dark: 20, got " + SiphonMath.manaGain(0, 0));
        helper.assertTrue(Math.abs(SiphonMath.manaGain(15, 0) - 150) < 1e-9, "bright: 150, got " + SiphonMath.manaGain(15, 0));
        helper.assertTrue(Math.abs(SiphonMath.manaGain(15, 20) - 270) < 1e-9, "sources capped: 270, got " + SiphonMath.manaGain(15, 20));
        helper.assertTrue(Math.abs(SiphonMath.manaGain(7.5, 3) - 109) < 1e-9, "109, got " + SiphonMath.manaGain(7.5, 3));
        helper.assertTrue(UmbralSiphonSpell.radius(1) == 8 && UmbralSiphonSpell.radius(2) == 11 && UmbralSiphonSpell.radius(3) == 14, "radius");
        helper.assertTrue(UmbralSiphonSpell.durationTicks(1) == 200 && UmbralSiphonSpell.durationTicks(3) == 360, "duration");
        helper.assertTrue(UmbralSiphonSpell.noticeRange(1) == 4.5 && UmbralSiphonSpell.noticeRange(2) == 4.0
                && UmbralSiphonSpell.noticeRange(3) == 3.5, "notice range");
        helper.assertTrue(spell().getManaCost(1) == 100 && spell().getManaCost(3) == 100, "mana 100");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, batch = "siphon_effectiveLightNightSky")
    public static void effectiveLightNightSky(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        long time = level.getDayTime();
        level.setDayTime(18000);
        helper.runAfterDelay(2, () -> {
            try {
                BlockPos open = helper.absolutePos(new BlockPos(2, 5, 2));
                double light = SiphonMath.effectiveLight(level, open);
                helper.assertFalse(level.isDay(), "setup: night");
                helper.assertTrue(Math.abs(light - 15 * 0.25) < 1e-6, "night sky 15 x 0.25, got " + light);
            } finally {
                level.setDayTime(time);
            }
            helper.succeed();
        });
    }

    @GameTest(template = TestSupport.FLOOR, timeoutTicks = 120, batch = "siphon_siphonGivesManaOverThreeSeconds")
    public static void siphonGivesManaOverThreeSeconds(GameTestHelper helper) {
        ServerPlayer p = caster(helper);
        glowstone(helper);
        helper.runAfterDelay(5, () -> {
            UmbralSiphonEntity zone = castZone(helper, p, 1);
            SiphonMath.Sample sample = SiphonMath.sample(helper.getLevel(), p.position(), UmbralSiphonSpell.radius(1));
            double expected = SiphonMath.manaGain(sample.avgLight(), sample.sources());
            helper.assertTrue(sample.sources() >= 4, "setup: glowstone counted, got " + sample.sources());
            helper.assertTrue(mana(p) == 0, "the cost is 100: " + mana(p));
            helper.assertTrue(zone.position().distanceTo(p.position()) < 1e-6, "zone at the caster's feet");
            helper.runAfterDelay(10, () -> helper.assertTrue(Math.abs(mana(p) - expected / 6) <= expected / 60 + 1,
                    "a sixth after 0.5 s: " + mana(p) + " of " + expected));
            helper.runAfterDelay(65, () -> {
                helper.assertTrue(Math.abs(mana(p) - expected) <= 2, "all of it after 3 s: " + mana(p) + " of " + expected);
                helper.succeed();
            });
        });
    }

    @GameTest(template = TestSupport.FLOOR, timeoutTicks = 500, batch = "siphon_scorchedLightGivesNothing")
    public static void scorchedLightGivesNothing(GameTestHelper helper) {
        ServerPlayer p = caster(helper);
        MagicData.getPlayerMagicData(p).setMana(1000);
        UmbralSiphonEntity first = castZone(helper, p, 1);
        helper.assertTrue(first.pendingMana() > 0, "first siphon pays: " + first.pendingMana());
        UmbralSiphonEntity second = castZone(helper, p, 1);
        helper.assertTrue(second.pendingMana() == 0, "scorched: " + second.pendingMana());
        helper.runAfterDelay(401, () -> {
            MagicData.getPlayerMagicData(p).setMana(1000);
            UmbralSiphonEntity third = castZone(helper, p, 1);
            SiphonMath.Sample sample = SiphonMath.sample(helper.getLevel(), third.position(), UmbralSiphonSpell.radius(1));
            double expected = SiphonMath.manaGain(sample.avgLight(), sample.sources());
            helper.assertTrue(Math.abs(third.pendingMana() - expected) < 1e-3, "the lock expired: " + third.pendingMana() + " of " + expected);
            helper.succeed();
        });
    }

    @GameTest(template = TestSupport.FLOOR, batch = "siphon_zoneCountsAsDark")
    public static void zoneCountsAsDark(GameTestHelper helper) {
        ServerPlayer p = caster(helper);
        BlockPos inside = p.blockPosition();
        BlockPos outside = inside.offset(12, 0, 0);
        helper.getLevel().setBlockAndUpdate(inside, Blocks.LIGHT.defaultBlockState());
        helper.getLevel().setBlockAndUpdate(outside, Blocks.LIGHT.defaultBlockState());
        helper.runAfterDelay(5, () -> {
            try {
                helper.assertFalse(DeepboundSet.inDarkness(p), "setup: lit");
                castZone(helper, p, 1);
                helper.assertTrue(DeepboundSet.inDarkness(p), "dark inside the zone");
                p.teleportTo(outside.getX() + 0.5, outside.getY(), outside.getZ() + 0.5);
                helper.assertFalse(DeepboundSet.inDarkness(p), "lit outside the zone");
            } finally {
                helper.getLevel().setBlockAndUpdate(outside, Blocks.AIR.defaultBlockState());
            }
            helper.succeed();
        });
    }

    @GameTest(template = TestSupport.FLOOR, timeoutTicks = 120, batch = "siphon_zoneLimitsMobSight")
    public static void zoneLimitsMobSight(GameTestHelper helper) {
        ServerPlayer p = caster(helper);
        Zombie far = zombie(helper, 8.5, 0.5);
        Zombie near = zombie(helper, 4.5, 0.5);
        Zombie hit = zombie(helper, 0.5, 8.5);
        far.setTarget(p);
        helper.assertTrue(far.getTarget() == p, "setup: aggro before the cast");
        castZone(helper, p, 1);
        helper.assertTrue(!canTarget(far, p), "8 blocks: unseen");
        helper.assertTrue(canTarget(near, p), "4 blocks: seen");
        helper.assertTrue(p.getVisibilityPercent(far) < 0.2, "visibility x0.18: " + p.getVisibilityPercent(far));
        TestSupport.hurt(hit, p.damageSources().playerAttack(p), 1);
        helper.runAfterDelay(40, () -> {
            helper.assertTrue(canTarget(hit, p), "hurt 2 s ago: seen from 8 blocks");
            helper.assertTrue(!canTarget(far, p), "still unseen at 8 blocks");
            helper.succeed();
        });
    }

    @GameTest(template = TestSupport.FLOOR, batch = "siphon_zoneDropsExistingAggro")
    public static void zoneDropsExistingAggro(GameTestHelper helper) {
        ServerPlayer p = caster(helper);
        Zombie far = zombie(helper, 8.5, 0.5);
        Zombie near = zombie(helper, 4.5, 0.5);
        far.setTarget(p);
        near.setTarget(p);
        castZone(helper, p, 1);
        helper.runAfterDelay(12, () -> {
            helper.assertTrue(far.getTarget() == null, "aggro at 8 blocks dropped: " + far.getTarget());
            helper.assertTrue(near.getTarget() == p, "aggro at 4 blocks kept: " + near.getTarget());
            helper.succeed();
        });
    }

    @GameTest(template = TestSupport.FLOOR, batch = "siphon_glowingDoublesNotice")
    public static void glowingDoublesNotice(GameTestHelper helper) {
        ServerPlayer p = caster(helper);
        Zombie far = zombie(helper, 8.5, 0.5);
        castZone(helper, p, 1);
        helper.assertTrue(!canTarget(far, p), "setup: unseen at 8 blocks");
        p.addEffect(new MobEffectInstance(MobEffects.GLOWING, 200));
        helper.assertTrue(canTarget(far, p), "glowing: 4.5 x 2 = 9 blocks");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, batch = "siphon_wardenIgnoresZone")
    public static void wardenIgnoresZone(GameTestHelper helper) {
        ServerPlayer p = caster(helper);
        Warden warden = helper.spawnWithNoFreeWill(EntityType.WARDEN, new Vec3(8.5, 2, 0.5));
        Zombie zombie = zombie(helper, 0.5, 8.5);
        castZone(helper, p, 1);
        LivingChangeTargetEvent wardenEvent = new LivingChangeTargetEvent(warden, p, LivingChangeTargetEvent.LivingTargetType.BEHAVIOR_TARGET);
        AddonEntities.onChangeTarget(wardenEvent);
        helper.assertFalse(wardenEvent.isCanceled(), "the Warden is not restricted");
        LivingChangeTargetEvent zombieEvent = new LivingChangeTargetEvent(zombie, p, LivingChangeTargetEvent.LivingTargetType.MOB_TARGET);
        AddonEntities.onChangeTarget(zombieEvent);
        helper.assertTrue(zombieEvent.isCanceled(), "setup: a zombie is restricted");
        helper.assertTrue(p.getVisibilityPercent(warden) == 1.0, "full visibility for the Warden: " + p.getVisibilityPercent(warden));
        helper.succeed();
    }
}
