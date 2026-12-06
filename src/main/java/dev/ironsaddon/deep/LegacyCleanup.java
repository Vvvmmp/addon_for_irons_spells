package dev.ironsaddon.deep;

import dev.ironsaddon.IronsAddon;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.neoforged.neoforge.common.NeoForgeMod;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

/** Cleans up state left behind by removed features. */
public final class LegacyCleanup {
    /** The creative-flight modifier of the removed Deep Burrow spell; it may survive in a saved player. */
    public static final ResourceLocation BURROW_FLIGHT_ID = IronsAddon.id("burrow_flight");

    private LegacyCleanup() {
    }

    public static void onLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        AttributeInstance flight = player.getAttribute(NeoForgeMod.CREATIVE_FLIGHT);
        if (flight == null || !flight.hasModifier(BURROW_FLIGHT_ID)) {
            return;
        }
        flight.removeModifier(BURROW_FLIGHT_ID);
        // Another source (creative, a dissolved player's own modifier) keeps the flight.
        if (!player.mayFly()) {
            player.getAbilities().flying = false;
        }
        player.onUpdateAbilities();
    }
}
