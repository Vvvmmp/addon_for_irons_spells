package dev.ironsaddon.client;

import dev.ironsaddon.network.PlayerStatePayload;

import java.util.HashMap;
import java.util.Map;

/** Client copy of the players' Deep state, by entity id. Plain Java: the common payload handler references it. */
public final class ClientState {
    private static final Map<Integer, PlayerStatePayload> STATES = new HashMap<>();

    private ClientState() {
    }

    public static void update(PlayerStatePayload state) {
        if (state.dissolved() || state.burrowed() || state.carrying()) {
            STATES.put(state.entityId(), state);
        } else {
            STATES.remove(state.entityId());
        }
    }

    public static boolean isDissolved(int entityId) {
        PlayerStatePayload state = STATES.get(entityId);
        return state != null && state.dissolved();
    }

    public static boolean isBurrowed(int entityId) {
        PlayerStatePayload state = STATES.get(entityId);
        return state != null && state.burrowed();
    }

    public static boolean isCarrying(int entityId) {
        PlayerStatePayload state = STATES.get(entityId);
        return state != null && state.carrying();
    }

    public static void clear() {
        STATES.clear();
    }
}
