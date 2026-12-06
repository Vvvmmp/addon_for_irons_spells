package dev.ironsaddon.item;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

/** Held in the offhand, condenses a Warden's sonic boom into Condensed Echo (see {@code EchoCatcher}). */
public class SculkSyphonItem extends Item {
    public SculkSyphonItem(Properties properties) {
        super(properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.irons_addon.sculk_syphon.desc").withStyle(ChatFormatting.DARK_AQUA));
    }
}
