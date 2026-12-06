package dev.echoofthedeep.item;

import io.redspace.ironsspellbooks.item.curios.CurioBaseItem;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

/**
 * Echo of the Deep: the legendary talisman. While it is worn in the necklace slot the wearer is dissolved (see
 * {@code Dissolution}).
 */
public class EchoOfTheDeepAmulet extends CurioBaseItem {
    public EchoOfTheDeepAmulet() {
        super(new Properties().stacksTo(1).rarity(Rarity.EPIC).fireResistant());
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.echo_of_the_deep.echo_of_the_deep.desc").withStyle(ChatFormatting.DARK_AQUA));
    }
}
