package dev.ironsaddon.mixin;

import dev.ironsaddon.deep.DeepboundSet;
import dev.ironsaddon.registry.AddonItems;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The Echo of the Deep also works as a Concentration Amulet: long casts cannot be interrupted. */
@Mixin(value = AbstractSpell.class, remap = false)
public abstract class AbstractSpellMixin {
    @Inject(method = "canBeInterrupted", at = @At("HEAD"), cancellable = true)
    private void irons_addon$echoConcentration(Player player, CallbackInfoReturnable<Boolean> cir) {
        if (player != null && DeepboundSet.hasCurio(player, AddonItems.ECHO_AMULET.get())) {
            cir.setReturnValue(false);
        }
    }
}
