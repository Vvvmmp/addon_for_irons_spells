package dev.ironsaddon.network;

import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

public final class AddonNetwork {
    private AddonNetwork() {
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("1");
        registrar.playToServer(LearnAddonSpellPayload.TYPE, LearnAddonSpellPayload.STREAM_CODEC, LearnAddonSpellPayload::handle);
        registrar.playToClient(PlayerStatePayload.TYPE, PlayerStatePayload.STREAM_CODEC, PlayerStatePayload::handle);
    }
}
