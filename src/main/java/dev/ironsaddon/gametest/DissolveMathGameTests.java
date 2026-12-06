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

    private static final AABB MOB = new AABB(-0.3, 0, -0.3, 0.3, 2, 0.3);

    @GameTest(template = TestSupport.FLOOR, batch = "dissolveMath_flowOutsideUnchanged")
    public static void flowOutsideUnchanged(GameTestHelper helper) {
        Vec3 far = new Vec3(2, 1, 0);
        Vec3 above = new Vec3(0, 3, 0);
        helper.assertTrue(DissolveMath.flowAround(far, MOB, 0.05, 0.3, 0).equals(far), "far point unchanged");
        helper.assertTrue(DissolveMath.flowAround(above, MOB, 0.05, 0.3, 0).equals(above), "point above unchanged");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, batch = "dissolveMath_flowInsidePushedOut")
    public static void flowInsidePushedOut(GameTestHelper helper) {
        Vec3 out = DissolveMath.flowAround(new Vec3(0.1, 1, 0), MOB, 0.05, 0.3, 0);
        helper.assertTrue(out.x > 0.35 && Math.abs(out.z) < EPS && Math.abs(out.y - 1) < EPS,
                "pushed out along +x, past the box: " + out);
        Vec3 axis = DissolveMath.flowAround(new Vec3(0, 1, 0), MOB, 0.05, 0.3, 0);
        helper.assertTrue(Math.abs(axis.x - (0.3 * Math.sqrt(2) + 0.05)) < EPS, "axis point to radius: " + axis);
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, batch = "dissolveMath_flowContinuous")
    public static void flowContinuous(GameTestHelper helper) {
        double outer = 0.3 * Math.sqrt(2) + 0.05 + 0.3;
        Vec3 edge = DissolveMath.flowAround(new Vec3(outer - 1e-4, 1, 0), MOB, 0.05, 0.3, 0);
        helper.assertTrue(Math.abs(edge.x - outer) < 1e-3, "no jump at the outer edge: " + edge);
        Vec3 a = DissolveMath.flowAround(new Vec3(0.2, 1, 0), MOB, 0.05, 0.3, 0);
        Vec3 b = DissolveMath.flowAround(new Vec3(0.21, 1, 0), MOB, 0.05, 0.3, 0);
        helper.assertTrue(b.x > a.x && b.x - a.x < 0.02, "monotonic and smooth: " + a + " " + b);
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
