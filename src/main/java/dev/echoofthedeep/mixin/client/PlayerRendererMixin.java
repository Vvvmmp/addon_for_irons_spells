package dev.echoofthedeep.mixin.client;

import dev.echoofthedeep.client.dissolve.DissolveRenderer;
import dev.echoofthedeep.deep.DissolvedState;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A dissolved player holding sneak in the air is drawn crouching: flight keeps the standing pose, so vanilla never
 * bends the model. The shift flag and onGround are synced to every client; the abilities are not.
 */
@Mixin(PlayerRenderer.class)
public abstract class PlayerRendererMixin {
    @Inject(method = "setModelProperties", at = @At("TAIL"))
    private void echo_of_the_deep$crouchInFlight(AbstractClientPlayer player, CallbackInfo ci) {
        if (DissolveRenderer.isCapturing() && DissolvedState.isDissolved(player) && player.isShiftKeyDown()
                && !player.onGround()) {
            ((PlayerRenderer) (Object) this).getModel().crouching = true;
        }
    }
}
