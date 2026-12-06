package dev.ironsaddon.gametest;

import dev.ironsaddon.IronsAddon;
import dev.ironsaddon.deep.DissolveMath;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The pure maths behind the dissolution cube cloud. */
@GameTestHolder(IronsAddon.MODID)
@PrefixGameTestTemplate(false)
public class DissolveMathGameTests {
    private static final double EPS = 1e-6;

    @GameTest(template = TestSupport.FLOOR, batch = "dissolveMath_jitterBounded")
    public static void jitterBounded(GameTestHelper helper) {
        for (int i = 0; i < 1000; i++) {
            Vec3 j = DissolveMath.jitter(i * 7919, i * 0.37f, 0.03f);
            helper.assertTrue(Math.abs(j.x) <= 0.03 + EPS && Math.abs(j.y) <= 0.03 + EPS && Math.abs(j.z) <= 0.03 + EPS,
                    "jitter out of bounds at " + i + ": " + j);
        }
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, batch = "dissolveMath_jitterDeterministic")
    public static void jitterDeterministic(GameTestHelper helper) {
        helper.assertTrue(DissolveMath.jitter(42, 13.5f, 0.03f).equals(DissolveMath.jitter(42, 13.5f, 0.03f)), "same args, same jitter");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, batch = "dissolveMath_deflectOutsideUnchanged")
    public static void deflectOutsideUnchanged(GameTestHelper helper) {
        AABB box = new AABB(0, 0, 0, 1, 2, 1);
        Vec3 point = new Vec3(2, 1, 0.5);
        helper.assertTrue(DissolveMath.deflect(point, box, 0.05).equals(point), "outside point unchanged");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, batch = "dissolveMath_deflectInsidePushedOut")
    public static void deflectInsidePushedOut(GameTestHelper helper) {
        Vec3 out = DissolveMath.deflect(new Vec3(0.1, 1, 0), new AABB(-0.3, 0, -0.3, 0.3, 2, 0.3), 0.05);
        helper.assertTrue(Math.abs(out.x - 0.35) < EPS && Math.abs(out.y - 1) < EPS && Math.abs(out.z) < EPS,
                "pushed out through +x to 0.35: " + out);
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, batch = "dissolveMath_trailLagFeetMost")
    public static void trailLagFeetMost(GameTestHelper helper) {
        helper.assertTrue(DissolveMath.trailLag(0, 1.8) == 1, "feet lag 1: " + DissolveMath.trailLag(0, 1.8));
        helper.assertTrue(DissolveMath.trailLag(1.8, 1.8) == 0, "head lag 0: " + DissolveMath.trailLag(1.8, 1.8));
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, batch = "dissolveMath_transitionClamped")
    public static void transitionClamped(GameTestHelper helper) {
        helper.assertTrue(DissolveMath.transition(100, 100, 0, 10) == 0, "0 at start");
        helper.assertTrue(DissolveMath.transition(100, 105, 0, 10) == 0.5f, "0.5 halfway");
        helper.assertTrue(DissolveMath.transition(100, 104, 1, 10) == 0.5f, "0.5 halfway via partial tick");
        helper.assertTrue(DissolveMath.transition(100, 110, 0, 10) == 1, "1 at the end");
        helper.assertTrue(DissolveMath.transition(100, 500, 0.5f, 10) == 1, "1 later");
        helper.assertTrue(DissolveMath.transition(100, 90, 0, 10) == 0, "0 before");
        helper.succeed();
    }
}
