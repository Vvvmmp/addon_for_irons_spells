package dev.ironsaddon.gametest;

import dev.ironsaddon.IronsAddon;
import dev.ironsaddon.deep.DissolvedLanding;
import dev.ironsaddon.deep.LegacyCleanup;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import dev.ironsaddon.deep.Dissolution;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForgeMod;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Dissolution flight and landing. NeoForge 21.1 never writes {@code abilities.mayfly} from the CREATIVE_FLIGHT
 * attribute: {@code Player#mayFly()} reads both, so that is what these tests check.
 */
@GameTestHolder(IronsAddon.MODID)
@PrefixGameTestTemplate(false)
public class DissolutionFlightGameTests {

    private static ServerPlayer dissolved(GameTestHelper helper) {
        ServerPlayer p = TestSupport.fakePlayer(helper);
        TestSupport.equipTalisman(p);
        helper.assertTrue(Dissolution.isDissolved(p), "setup: dissolved");
        return p;
    }

    /** Air from {@code fromY} up to {@code toY} (relative) in the column at relative x=2, z=2. */
    private static void clearColumn(GameTestHelper helper, int fromY, int toY) {
        for (int y = fromY; y <= toY; y++) {
            helper.setBlock(new BlockPos(2, y, 2), Blocks.AIR);
        }
    }

    @GameTest(template = TestSupport.FLOOR, batch = "dissolution_flightWhileDissolved")
    public static void flightWhileDissolved(GameTestHelper helper) {
        ServerPlayer p = dissolved(helper);
        TestSupport.tick(p, 1);
        helper.assertTrue(p.getAttributeValue(NeoForgeMod.CREATIVE_FLIGHT) > 0, "creative flight attribute");
        helper.assertTrue(p.mayFly(), "may fly");
        helper.assertTrue(p.getAbilities().getFlyingSpeed() == Dissolution.FLY_SPEED, "fly speed " + p.getAbilities().getFlyingSpeed());
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, batch = "dissolution_legacyBurrowFlightRemovedOnLogin")
    public static void legacyBurrowFlightRemovedOnLogin(GameTestHelper helper) {
        ServerPlayer p = TestSupport.fakePlayer(helper);
        p.getAttribute(NeoForgeMod.CREATIVE_FLIGHT).addTransientModifier(
                new AttributeModifier(LegacyCleanup.BURROW_FLIGHT_ID, 1, AttributeModifier.Operation.ADD_VALUE));
        p.getAbilities().flying = true;
        helper.assertTrue(p.mayFly(), "setup: legacy modifier gives flight");
        LegacyCleanup.onLoggedIn(new PlayerEvent.PlayerLoggedInEvent(p));
        helper.assertFalse(p.getAttribute(NeoForgeMod.CREATIVE_FLIGHT).hasModifier(LegacyCleanup.BURROW_FLIGHT_ID), "modifier removed");
        helper.assertFalse(p.mayFly(), "may fly after login cleanup");
        helper.assertFalse(p.getAbilities().flying, "still flying after login cleanup");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, batch = "dissolution_legacyBurrowSpeedResetOnLogin")
    public static void legacyBurrowSpeedResetOnLogin(GameTestHelper helper) {
        for (double share : new double[]{0.45, 0.55, 0.65}) {
            ServerPlayer p = TestSupport.fakePlayer(helper);
            p.getAbilities().setFlyingSpeed((float) (share * 0.02f));
            p.getAbilities().flying = true;
            LegacyCleanup.onLoggedIn(new PlayerEvent.PlayerLoggedInEvent(p));
            helper.assertTrue(p.getAbilities().getFlyingSpeed() == 0.05f, "speed reset " + p.getAbilities().getFlyingSpeed());
            helper.assertFalse(p.getAbilities().flying, "still flying");
        }
        ServerPlayer d = dissolved(helper);
        TestSupport.tick(d, 1);
        d.getAbilities().flying = true;
        LegacyCleanup.onLoggedIn(new PlayerEvent.PlayerLoggedInEvent(d));
        helper.assertTrue(d.getAbilities().getFlyingSpeed() == Dissolution.FLY_SPEED, "dissolution speed untouched");
        helper.assertTrue(d.getAbilities().flying, "dissolved flight untouched");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, batch = "dissolution_flightRemovedOnReveal")
    public static void flightRemovedOnReveal(GameTestHelper helper) {
        ServerPlayer p = dissolved(helper);
        p.getAbilities().flying = true;
        Dissolution.reveal(p);
        TestSupport.tick(p, 1);
        helper.assertFalse(p.mayFly(), "may fly after reveal");
        helper.assertFalse(p.getAbilities().flying, "still flying after reveal");
        helper.assertTrue(p.getAbilities().getFlyingSpeed() == 0.05f, "fly speed restored");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, batch = "dissolution_flightRemovedWhenTalismanRemoved")
    public static void flightRemovedWhenTalismanRemoved(GameTestHelper helper) {
        ServerPlayer p = dissolved(helper);
        p.getAbilities().flying = true;
        TestSupport.equipCurio(p, "necklace", ItemStack.EMPTY);
        TestSupport.tick(p, 1);
        helper.assertFalse(p.mayFly(), "may fly without the talisman");
        helper.assertFalse(p.getAbilities().flying, "still flying without the talisman");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, batch = "dissolution_creativeKeepsFlight")
    public static void creativeKeepsFlight(GameTestHelper helper) {
        ServerPlayer p = TestSupport.fakePlayer(helper);
        p.setGameMode(GameType.CREATIVE);
        TestSupport.equipTalisman(p);
        TestSupport.tick(p, 1);
        Vec3 air = helper.absoluteVec(new Vec3(2.5, 6, 2.5));
        p.moveTo(air.x, air.y, air.z);
        p.getAbilities().flying = true;
        Dissolution.reveal(p);
        TestSupport.tick(p, 1);
        helper.assertTrue(p.getAbilities().mayfly, "creative mayfly");
        helper.assertTrue(p.getAbilities().flying, "creative still flying");
        helper.assertTrue(p.getY() > air.y - 0.5, "creative flyer not pulled down: y " + p.getY());
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, batch = "dissolution_landsOnBlockBelow")
    public static void landsOnBlockBelow(GameTestHelper helper) {
        helper.setBlock(new BlockPos(2, 1, 2), Blocks.STONE);
        clearColumn(helper, 2, 8);
        ServerPlayer p = dissolved(helper);
        Vec3 air = helper.absoluteVec(new Vec3(2.5, 7, 2.5));
        p.moveTo(air.x, air.y, air.z);
        p.getAbilities().flying = true;
        p.fallDistance = 3;
        Dissolution.reveal(p);
        TestSupport.tick(p, 1);
        double floorTop = helper.absolutePos(new BlockPos(2, 1, 2)).getY() + 1;
        helper.assertTrue(p.onGround() || Math.abs(p.getY() - floorTop) < 0.01, "landed: y " + p.getY() + " floor " + floorTop);
        helper.assertTrue(p.fallDistance == 0, "fall distance " + p.fallDistance);
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, batch = "dissolution_landsInWaterSurface")
    public static void landsInWaterSurface(GameTestHelper helper) {
        helper.setBlock(new BlockPos(2, 0, 2), Blocks.STONE);
        for (int y = 1; y <= 3; y++) {
            helper.setBlock(new BlockPos(2, y, 2), Blocks.WATER);
        }
        clearColumn(helper, 4, 10);
        ServerPlayer p = dissolved(helper);
        Vec3 air = helper.absoluteVec(new Vec3(2.5, 9, 2.5));
        p.moveTo(air.x, air.y, air.z);
        p.getAbilities().flying = true;
        Dissolution.reveal(p);
        TestSupport.tick(p, 1);
        double waterTop = helper.absolutePos(new BlockPos(2, 3, 2)).getY();
        helper.assertTrue(Math.abs(p.getY() - waterTop) < 0.01, "in top water block: y " + p.getY() + " expected " + waterTop);
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, batch = "dissolution_noLandingOverVoid")
    public static void noLandingOverVoid(GameTestHelper helper) {
        BlockPos top = helper.absolutePos(new BlockPos(2, 6, 2));
        for (int y = top.getY(); y >= helper.getLevel().getMinBuildHeight(); y--) {
            helper.getLevel().setBlock(new BlockPos(top.getX(), y, top.getZ()), Blocks.AIR.defaultBlockState(), 2);
        }
        helper.assertTrue(DissolvedLanding.find(helper.getLevel(), Vec3.atBottomCenterOf(top)).isEmpty(), "no landing over the void");
        helper.succeed();
    }
}
