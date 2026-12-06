package dev.echoofthedeep.mixin;

import dev.echoofthedeep.deep.DissolvedState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A dissolved player passes through creatures: no push either way. */
@Mixin(LivingEntity.class)
public abstract class LivingEntityPushMixin {
    @Inject(method = "isPushable", at = @At("HEAD"), cancellable = true)
    private void echo_of_the_deep$dissolvedNotPushable(CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this instanceof Player player && DissolvedState.isDissolvedForPush(player)) {
            cir.setReturnValue(false);
        }
    }

    /** Called both for a creature pushing another and for it being pushed by it. */
    @Inject(method = "doPush", at = @At("HEAD"), cancellable = true)
    private void echo_of_the_deep$dissolvedDoesNotPush(Entity other, CallbackInfo ci) {
        if (((Object) this instanceof Player self && DissolvedState.isDissolvedForPush(self))
                || (other instanceof Player player && DissolvedState.isDissolvedForPush(player))) {
            ci.cancel();
        }
    }
}
