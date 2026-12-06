package dev.ironsaddon.network;

import dev.ironsaddon.IronsAddon;
import dev.ironsaddon.client.ClientState;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Server to client: a player's Deep state, for rendering (dissolved cloud, burrowed, carrying). */
public record PlayerStatePayload(int entityId, boolean dissolved, boolean burrowed, boolean carrying) implements CustomPacketPayload {
    public static final Type<PlayerStatePayload> TYPE = new Type<>(IronsAddon.id("player_state"));
    public static final StreamCodec<ByteBuf, PlayerStatePayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, PlayerStatePayload::entityId,
            ByteBufCodecs.BOOL, PlayerStatePayload::dissolved,
            ByteBufCodecs.BOOL, PlayerStatePayload::burrowed,
            ByteBufCodecs.BOOL, PlayerStatePayload::carrying,
            PlayerStatePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    /** Runs on the client only (play-to-client payload). */
    public static void handle(PlayerStatePayload payload, IPayloadContext context) {
        context.enqueueWork(() -> ClientState.update(payload));
    }
}
