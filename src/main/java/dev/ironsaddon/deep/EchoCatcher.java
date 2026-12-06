package dev.ironsaddon.deep;

import dev.ironsaddon.registry.AddonItems;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

/**
 * Sculk Syphon: every Warden sonic boom that reaches a player holding it in the offhand condenses into one echo.
 * Runs before shields, Evasion and Shroud get to cancel the hit, so a blocked or dodged boom still counts;
 * a boom swallowed by Dissolution does not.
 */
public final class EchoCatcher {
    private EchoCatcher() {
    }

    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (!(event.getEntity() instanceof Player player) || player.level().isClientSide
                || !event.getSource().is(DamageTypes.SONIC_BOOM)
                || !(event.getSource().getEntity() instanceof Warden)
                || !player.getOffhandItem().is(AddonItems.SCULK_SYPHON.get())
                || Dissolution.isDissolved(player)) {
            return;
        }
        ItemStack echo = new ItemStack(AddonItems.CONDENSED_ECHO.get());
        if (!player.getInventory().add(echo)) {
            player.drop(echo, false);
        }
        player.level().playSound(null, player.blockPosition(), SoundEvents.SCULK_CATALYST_BLOOM, SoundSource.PLAYERS, 1f, 0.8f);
    }
}
