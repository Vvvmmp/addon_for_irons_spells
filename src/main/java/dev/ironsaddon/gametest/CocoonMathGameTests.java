package dev.ironsaddon.gametest;

import dev.ironsaddon.IronsAddon;
import dev.ironsaddon.deep.CocoonMath;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The pure timing maths behind the living Stasis Cocoon. */
@GameTestHolder(IronsAddon.MODID)
@PrefixGameTestTemplate(false)
public class CocoonMathGameTests {

    @GameTest(template = TestSupport.FLOOR, batch = "cocoonMath_heartbeatRange")
    public static void heartbeatRange(GameTestHelper helper) {
        for (float t = 0; t <= 200; t += 0.25f) {
            float h = CocoonMath.heartbeat(t);
            helper.assertTrue(h >= 0 && h <= 1, "heartbeat out of [0, 1] at " + t + ": " + h);
        }
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, batch = "cocoonMath_heartbeatDoubleBeat")
    public static void heartbeatDoubleBeat(GameTestHelper helper) {
        float first = CocoonMath.heartbeat(0);
        float second = CocoonMath.heartbeat(8);
        float between = CocoonMath.heartbeat(4);
        helper.assertTrue(first > 0.7f, "first beat at tick 0: " + first);
        helper.assertTrue(second > 0.7f, "second beat at tick 8: " + second);
        helper.assertTrue(between < first && between < second, "dip between the beats at tick 4: " + between);
        helper.assertTrue(CocoonMath.heartbeat(25) < 0.1f, "quiet at tick 25: " + CocoonMath.heartbeat(25));
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, batch = "cocoonMath_heartbeatPeriodic")
    public static void heartbeatPeriodic(GameTestHelper helper) {
        for (float t = 0; t <= 120; t += 0.5f) {
            helper.assertTrue(CocoonMath.heartbeat(t) == CocoonMath.heartbeat(t + 40),
                    "heartbeat(" + t + ") != heartbeat(" + (t + 40) + ")");
        }
        helper.succeed();
    }

    @GameTest(template = TestSupport.FLOOR, batch = "cocoonMath_swayRange")
    public static void swayRange(GameTestHelper helper) {
        for (float t = 0; t <= 200; t += 0.25f) {
            float s = CocoonMath.sway(t);
            helper.assertTrue(s >= -1 && s <= 1, "sway out of [-1, 1] at " + t + ": " + s);
        }
        helper.succeed();
    }
}
