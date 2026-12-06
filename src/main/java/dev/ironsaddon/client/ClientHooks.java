package dev.ironsaddon.client;

import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;

/** Client-only entry points; common code calls these only when {@code level.isClientSide}. */
public final class ClientHooks {
    private ClientHooks() {
    }

    public static void openManuscript(InteractionHand hand) {
        Minecraft.getInstance().setScreen(new ManuscriptScreen(hand));
    }
}
