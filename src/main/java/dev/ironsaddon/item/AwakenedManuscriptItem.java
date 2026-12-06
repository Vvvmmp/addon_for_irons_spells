package dev.ironsaddon.item;

import dev.ironsaddon.IronsAddon;
import dev.ironsaddon.client.ClientHooks;
import dev.ironsaddon.registry.AddonSpells;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.capabilities.magic.SyncedSpellData;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * The Awakened Manuscript teaches the addon's eldritch spells, chosen on a screen.
 * Iron's own Eldritch Manuscript cannot teach them (see the research screen and learn packet mixins).
 */
public class AwakenedManuscriptItem extends Item {
    public AwakenedManuscriptItem(Properties properties) {
        super(properties);
    }

    public static boolean isAddonSpell(AbstractSpell spell) {
        return spell.getSpellResource().getNamespace().equals(IronsAddon.MODID);
    }

    /** Enabled addon spells the player has not learned yet, in registration order. */
    public static List<AbstractSpell> learnable(Player player) {
        SyncedSpellData data = MagicData.getPlayerMagicData(player).getSyncedData();
        return AddonSpells.SPELLS.getEntries().stream()
                .<AbstractSpell>map(holder -> holder.get())
                .filter(spell -> spell.isEnabled() && !data.isSpellLearned(spell))
                .toList();
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide) {
            if (learnable(player).isEmpty()) {
                player.displayClientMessage(Component.translatable("message.irons_addon.nothing_to_learn"), true);
                return InteractionResultHolder.fail(stack);
            }
            ClientHooks.openManuscript(hand);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.irons_addon.awakened_manuscript.desc").withStyle(ChatFormatting.DARK_PURPLE));
    }
}
