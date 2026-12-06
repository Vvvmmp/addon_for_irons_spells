package dev.echoofthedeep.gametest;

import dev.echoofthedeep.EchoOfTheDeep;
import dev.echoofthedeep.deep.DissolveMath;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The pure maths behind the dissolution cube cloud. */
@GameTestHolder(EchoOfTheDeep.MODID)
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

    @GameTest(template = TestSupport.FLOOR, batch = "dissolveMath_trailReachBounded")
    public static void trailReachBounded(GameTestHelper helper) {
        double slow = 0.2 * DissolveMath.trailScale(0.2, 1.5);
        helper.assertTrue(Math.abs(slow - 0.2) < 0.01, "a walking trail is kept: " + slow);
        double fast = 12 * DissolveMath.trailScale(12, 1.5);
        helper.assertTrue(fast <= 1.5 && fast > 1.4, "a flight trail stays within the reach: " + fast);
        double mid = 3 * DissolveMath.trailScale(3, 1.5);
        helper.assertTrue(mid > 1.2 * DissolveMath.trailScale(1.2, 1.5) && mid < fast, "farther stays farther: " + mid);
        helper.assertTrue(DissolveMath.trailScale(0, 1.5) == 1, "no offset, no scaling");
        helper.succeed();
    }

    /** Quad axes: [0] a face towards +z, [1] towards -z, [2] towards +x; each u, v, normal. */
    private static final float[] AXES = {
            1, 0, 0, 0, 1, 0, 0, 0, 1,
            1, 0, 0, 0, -1, 0, 0, 0, -1,
            0, 0, 1, 0, 1, 0, 1, 0, 0};
    /** A unit quad at z = 0.03, from the origin along +x and +y. */
    private static final float[] QUAD = {0, 0, 0.03f, 1, 0, 0.03f, 1, 1, 0.03f, 0, 1, 0.03f};

    @GameTest(template = TestSupport.FLOOR, batch = "dissolveMath_coversParallelUnder")
    public static void coversParallelUnder(GameTestHelper helper) {
        helper.assertTrue(DissolveMath.covers(AXES, 0, QUAD, 0, 1, 1, 0, 0.5f, 0.5f, 0, 0.01f), "a hat covers the head under it");
        helper.assertTrue(DissolveMath.covers(AXES, 0, QUAD, 0, 1, 1, 9, 0.5f, 0.5f, 0, 0.01f), "a back face is covered too");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, batch = "dissolveMath_coversNotSideways")
    public static void coversNotSideways(GameTestHelper helper) {
        helper.assertFalse(DissolveMath.covers(AXES, 0, QUAD, 0, 1, 1, 18, 0.5f, 0.5f, 0, 0.01f),
                "a perpendicular face (an item's edge) is not covered");
        helper.assertFalse(DissolveMath.covers(AXES, 0, QUAD, 0, 1, 1, 0, 1.03f, 0.5f, 0, 0.01f),
                "a cube beside the quad (the next pixel of a diagonal) is not covered");
        helper.assertFalse(DissolveMath.covers(AXES, 0, QUAD, 0, 1, 1, 0, 0.5f, -0.03f, 0, 0.01f), "below the quad either");
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, batch = "dissolveMath_bodyLayers")
    public static void bodyLayers(GameTestHelper helper) {
        for (String name : new String[]{"entity_cutout", "armor_cutout_no_cull", "item_entity_translucent_cull",
                "neoforge_item_entity_cutout", "neoforge_entity_unlit_translucent"}) {
            helper.assertTrue(DissolveMath.isBodyLayer(name), "a body layer: " + name);
        }
        for (String name : new String[]{"entity_glint", "armor_entity_glint", "entity_shadow", "neoforge_text", "lines"}) {
            helper.assertFalse(DissolveMath.isBodyLayer(name), "not a body layer: " + name);
        }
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
