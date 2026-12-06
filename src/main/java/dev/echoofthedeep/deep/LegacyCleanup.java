package dev.echoofthedeep.deep;

import dev.echoofthedeep.EchoOfTheDeep;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.neoforged.neoforge.common.NeoForgeMod;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

/** Cleans up state left behind by removed features. */
public final class LegacyCleanup {
    /** The creative-flight modifier of the removed Deep Burrow spell; it may survive in a saved player. */
    public static final ResourceLocation BURROW_FLIGHT_ID = EchoOfTheDeep.id("burrow_flight");

    /** The removed spell's fly speeds per level: shares of walking speed. */
    private static final double[] BURROW_SPEEDS = {0.45, 0.55, 0.65};
    private static final float WALK_FLY_SPEED = 0.02f;
    private static final float DEFAULT_FLY_SPEED = 0.05f;

    private LegacyCleanup() {
    }

    public static void onLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        // The modifier is transient (never saved); what a mid-burrow save keeps is the crawl fly speed.
        AttributeInstance flight = player.getAttribute(NeoForgeMod.CREATIVE_FLIGHT);
        boolean leftover = false;
        if (flight != null && flight.hasModifier(BURROW_FLIGHT_ID)) {
            flight.removeModifier(BURROW_FLIGHT_ID);
            leftover = true;
        }
        float speed = player.getAbilities().getFlyingSpeed();
        for (double share : BURROW_SPEEDS) {
            if (speed == (float) (share * WALK_FLY_SPEED)) {
                player.getAbilities().setFlyingSpeed(DEFAULT_FLY_SPEED);
                leftover = true;
            }
        }
        if (!leftover) {
            return;
        }
        // Another source (creative, a dissolved player's own modifier) keeps the flight.
        if (!player.mayFly()) {
            player.getAbilities().flying = false;
        }
        player.onUpdateAbilities();
    }
}
