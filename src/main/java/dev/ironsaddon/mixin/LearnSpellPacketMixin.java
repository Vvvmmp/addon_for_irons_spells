package dev.ironsaddon.mixin;

import dev.ironsaddon.item.AwakenedManuscriptItem;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.network.spells.LearnSpellPacket;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The Eldritch Manuscript's learn request is refused for the addon's spells: only the Awakened Manuscript teaches them. */
@Mixin(value = LearnSpellPacket.class, remap = false)
public abstract class LearnSpellPacketMixin {
    @Inject(method = "handle", at = @At("HEAD"), cancellable = true)
    private static void irons_addon$refuseAddonSpells(LearnSpellPacket packet, IPayloadContext context, CallbackInfo ci) {
        if (AwakenedManuscriptItem.isAddonSpell(SpellRegistry.getSpell(((LearnSpellPacketAccessor) (Object) packet).irons_addon$spell()))) {
            ci.cancel();
        }
    }
}
