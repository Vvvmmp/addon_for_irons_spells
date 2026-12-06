package dev.ironsaddon.item;

import io.redspace.ironsspellbooks.api.registry.AttributeRegistry;
import io.redspace.ironsspellbooks.item.SpellBook;
import io.redspace.ironsspellbooks.item.weapons.AttributeContainer;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.Rarity;

/** Codex of the Deep: the Netherite Spell Book reforged; 12 slots, +200 mana, +20% cooldown reduction, +10% eldritch power. */
public class DeepCodexItem extends SpellBook {
    public static final int SLOTS = 12;

    public DeepCodexItem() {
        super(SLOTS, new Properties().stacksTo(1).rarity(Rarity.EPIC).fireResistant());
        withSpellbookAttributes(
                new AttributeContainer(AttributeRegistry.COOLDOWN_REDUCTION, 0.20, AttributeModifier.Operation.ADD_MULTIPLIED_BASE),
                new AttributeContainer(AttributeRegistry.MAX_MANA, 200, AttributeModifier.Operation.ADD_VALUE),
                new AttributeContainer(AttributeRegistry.ELDRITCH_SPELL_POWER, 0.10, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
    }
}
