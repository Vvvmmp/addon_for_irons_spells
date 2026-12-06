package dev.ironsaddon.registry;

import dev.ironsaddon.IronsAddon;
import dev.ironsaddon.spells.AbyssalDiscordSpell;
import dev.ironsaddon.spells.DeepBurrowSpell;
import dev.ironsaddon.spells.HollowVesselSpell;
import dev.ironsaddon.spells.StasisCocoonSpell;
import dev.ironsaddon.spells.UmbralSiphonSpell;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class AddonSpells {
    public static final DeferredRegister<AbstractSpell> SPELLS = DeferredRegister.create(SpellRegistry.SPELL_REGISTRY_KEY, IronsAddon.MODID);

    public static final DeferredHolder<AbstractSpell, HollowVesselSpell> HOLLOW_VESSEL = SPELLS.register("hollow_vessel", HollowVesselSpell::new);
    public static final DeferredHolder<AbstractSpell, StasisCocoonSpell> STASIS_COCOON = SPELLS.register("stasis_cocoon", StasisCocoonSpell::new);

    public static final DeferredHolder<AbstractSpell, AbyssalDiscordSpell> ABYSSAL_DISCORD = SPELLS.register("abyssal_discord", AbyssalDiscordSpell::new);
    public static final DeferredHolder<AbstractSpell, UmbralSiphonSpell> UMBRAL_SIPHON = SPELLS.register("umbral_siphon", UmbralSiphonSpell::new);
    public static final DeferredHolder<AbstractSpell, DeepBurrowSpell> DEEP_BURROW = SPELLS.register("deep_burrow", DeepBurrowSpell::new);

    private AddonSpells() {
    }
}
