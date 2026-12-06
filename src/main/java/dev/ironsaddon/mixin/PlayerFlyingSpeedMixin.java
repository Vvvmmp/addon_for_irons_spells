package dev.ironsaddon.mixin;

import dev.ironsaddon.burrow.Burrow;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Deep Burrow: sprinting does not double the flying speed in rock (both sides, so client movement matches). */
@Mixin(Player.class)
public abstract class PlayerFlyingSpeedMixin {
    @Inject(method = "getFlyingSpeed", at = @At("HEAD"), cancellable = true)
    private void irons_addon$burrowSpeed(CallbackInfoReturnable<Float> cir) {
        Player player = (Player) (Object) this;
        if (player.getAbilities().flying && !player.isPassenger() && Burrow.isBurrowed(player)) {
            cir.setReturnValue(player.getAbilities().getFlyingSpeed());
        }
    }
}
