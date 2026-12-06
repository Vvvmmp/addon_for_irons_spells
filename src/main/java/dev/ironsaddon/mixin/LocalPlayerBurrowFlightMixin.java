package dev.ironsaddon.mixin;

import dev.ironsaddon.burrow.Burrow;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Abilities;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Deep Burrow: while burrowed the client never switches flight off by itself (landing on an unpassable block inside
 * rock, or double-tapping jump). Otherwise it falls through the rock until the server's flying=true comes back.
 */
@Mixin(LocalPlayer.class)
public abstract class LocalPlayerBurrowFlightMixin {
    @Redirect(method = "aiStep", at = @At(value = "FIELD", target = "Lnet/minecraft/world/entity/player/Abilities;flying:Z", opcode = Opcodes.PUTFIELD))
    private void irons_addon$keepBurrowFlight(Abilities abilities, boolean flying) {
        abilities.flying = flying || Burrow.isBurrowed((LocalPlayer) (Object) this);
    }
}
