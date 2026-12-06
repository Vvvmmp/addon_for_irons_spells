package dev.ironsaddon.deep;

import net.minecraft.world.entity.player.Player;

import java.util.HashSet;
import java.util.Set;

/**
 * Whether a player is dissolved, on either side. The server computes it; the client reads the entity ids that
 * {@code ClientState} copies in from the state payloads. No client imports: common code (mixins) calls it.
 */
public final class DissolvedState {
    private static final Set<Integer> CLIENT = new HashSet<>();

    private DissolvedState() {
    }

    public static boolean isDissolved(Player player) {
        return player.level().isClientSide ? CLIENT.contains(player.getId()) : Dissolution.isDissolved(player);
    }

    public static void setClient(int entityId, boolean dissolved) {
        if (dissolved) {
            CLIENT.add(entityId);
        } else {
            CLIENT.remove(entityId);
        }
    }

    public static void clearClient() {
        CLIENT.clear();
    }
}
