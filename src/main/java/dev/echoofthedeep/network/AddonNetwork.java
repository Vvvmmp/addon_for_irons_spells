package dev.echoofthedeep.network;

import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

public final class AddonNetwork {
    private AddonNetwork() {
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("1");
        registrar.playToClient(PlayerStatePayload.TYPE, PlayerStatePayload.STREAM_CODEC, PlayerStatePayload::handle);
    }
}
