package dev.ironsaddon.mixin;

import dev.ironsaddon.item.AwakenedManuscriptItem;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.gui.EldritchResearchScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.List;

/** Iron's research screen (Eldritch Manuscript) does not list the addon's spells. */
@Mixin(value = EldritchResearchScreen.class, remap = false)
public abstract class EldritchResearchScreenMixin {
    @Redirect(method = "init", at = @At(value = "INVOKE",
            target = "Lio/redspace/ironsspellbooks/api/registry/SpellRegistry;getEnabledSpells()Ljava/util/List;"))
    private List<AbstractSpell> irons_addon$hideAddonSpells() {
        return SpellRegistry.getEnabledSpells().stream().filter(spell -> !AwakenedManuscriptItem.isAddonSpell(spell)).toList();
    }
}
