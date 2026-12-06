package dev.echoofthedeep.network;

import dev.echoofthedeep.EchoOfTheDeep;
import dev.echoofthedeep.client.ClientState;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Server to client: whether a player is dissolved, for rendering the cube cloud. */
public record PlayerStatePayload(int entityId, boolean dissolved) implements CustomPacketPayload {
    public static final Type<PlayerStatePayload> TYPE = new Type<>(EchoOfTheDeep.id("player_state"));
    public static final StreamCodec<ByteBuf, PlayerStatePayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, PlayerStatePayload::entityId,
            ByteBufCodecs.BOOL, PlayerStatePayload::dissolved,
            PlayerStatePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    /** Runs on the client only (play-to-client payload). */
    public static void handle(PlayerStatePayload payload, IPayloadContext context) {
        context.enqueueWork(() -> ClientState.update(payload, context.player().level().getGameTime()));
    }
}
