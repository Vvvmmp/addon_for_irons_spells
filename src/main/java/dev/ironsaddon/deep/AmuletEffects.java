package dev.ironsaddon.deep;

import dev.ironsaddon.registry.AddonItems;
import io.redspace.ironsspellbooks.registries.MobEffectRegistry;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.gameevent.GameEvent;
import net.neoforged.neoforge.event.VanillaGameEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/** Echo of the Deep: silent movement, and Darkness turned into Planar Sight. */
public final class AmuletEffects {
    public static final int ECHO_VISION_TICKS = 60;

    private AmuletEffects() {}

    private static boolean wears(Player player) {
        return DeepboundSet.hasCurio(player, AddonItems.ECHO_AMULET.get());
    }

    public static void onGameEvent(VanillaGameEvent event) {
        var type = event.getVanillaEvent();
        boolean movement = type.is(GameEvent.STEP) || type.is(GameEvent.HIT_GROUND) || type.is(GameEvent.SWIM) || type.is(GameEvent.SPLASH);
        if (movement && event.getCause() instanceof Player player && wears(player)) {
            event.setCanceled(true);
        }
    }

    public static void onPlayerTick(PlayerTickEvent.Post event) {
        Player player = event.getEntity();
        if (player.level().isClientSide || player.tickCount % 10 != 0) {
            return;
        }
        if (player.hasEffect(MobEffects.DARKNESS) && wears(player)) {
            player.removeEffect(MobEffects.DARKNESS);
            player.addEffect(new MobEffectInstance(MobEffectRegistry.PLANAR_SIGHT, ECHO_VISION_TICKS, 0, true, false, false));
        }
    }
}
