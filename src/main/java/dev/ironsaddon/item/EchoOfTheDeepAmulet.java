package dev.ironsaddon.item;

import io.redspace.ironsspellbooks.item.curios.CurioBaseItem;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

/**
 * Echo of the Deep: a necklace with no stats. Long casts cannot be interrupted, steps make no sound the sculk can hear,
 * and the Warden's Darkness turns into echo-vision (see {@code AmuletEffects} and the concentration mixin).
 */
public class EchoOfTheDeepAmulet extends CurioBaseItem {
    public EchoOfTheDeepAmulet() {
        super(new Properties().stacksTo(1).rarity(Rarity.EPIC).fireResistant());
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.irons_addon.echo_of_the_deep.desc").withStyle(ChatFormatting.DARK_AQUA));
    }
}
