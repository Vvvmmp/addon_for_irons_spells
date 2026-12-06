package dev.ironsaddon.registry;

import dev.ironsaddon.IronsAddon;
import dev.ironsaddon.cocoon.Cocoon;
import dev.ironsaddon.discord.Madness;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.effect.MobEffect;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class AddonEffects {
    public static final DeferredRegister<MobEffect> EFFECTS = DeferredRegister.create(Registries.MOB_EFFECT, IronsAddon.MODID);

    /** Stasis Cocoon: the mob is frozen and invulnerable. Neutral; no HUD or inventory icon (client extension). */
    public static final DeferredHolder<MobEffect, MobEffect> STASIS = EFFECTS.register("stasis", Cocoon.StasisEffect::new);

    /** Abyssal Discord: the mob turns on other mobs. Harmful; amplifier = spell level - 1. */
    public static final DeferredHolder<MobEffect, MobEffect> MADNESS = EFFECTS.register("madness", Madness.MadnessEffect::new);

    private AddonEffects() {
    }
}
