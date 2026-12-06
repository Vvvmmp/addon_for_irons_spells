package dev.ironsaddon.client;

import dev.ironsaddon.deep.DissolvedState;
import dev.ironsaddon.network.PlayerStatePayload;

import java.util.HashMap;
import java.util.Map;

/** Client copy of the players' Deep state, by entity id. Plain Java: the common payload handler references it. */
public final class ClientState {
    private static final Map<Integer, PlayerStatePayload> STATES = new HashMap<>();
    /** Game time when each player's dissolved flag last changed, for the crumble and reveal transitions. */
    private static final Map<Integer, Long> DISSOLVED_CHANGED_AT = new HashMap<>();

    private ClientState() {
    }

    public static void update(PlayerStatePayload state, long gameTime) {
        if (state.dissolved() != isDissolved(state.entityId())) {
            DISSOLVED_CHANGED_AT.put(state.entityId(), gameTime);
        }
        DissolvedState.setClient(state.entityId(), state.dissolved());
        if (state.dissolved() || state.carrying()) {
            STATES.put(state.entityId(), state);
        } else {
            STATES.remove(state.entityId());
        }
    }

    public static boolean isDissolved(int entityId) {
        PlayerStatePayload state = STATES.get(entityId);
        return state != null && state.dissolved();
    }

    public static boolean isCarrying(int entityId) {
        PlayerStatePayload state = STATES.get(entityId);
        return state != null && state.carrying();
    }

    /** Game time when the player's dissolved flag last changed, or {@link Long#MIN_VALUE} if never seen changing. */
    public static long dissolvedChangedAt(int entityId) {
        return DISSOLVED_CHANGED_AT.getOrDefault(entityId, Long.MIN_VALUE);
    }

    public static void clear() {
        STATES.clear();
        DISSOLVED_CHANGED_AT.clear();
        DissolvedState.clearClient();
    }
}
