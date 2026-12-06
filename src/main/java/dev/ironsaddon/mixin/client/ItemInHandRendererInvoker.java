package dev.ironsaddon.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** The first-person hand with its item, so a dissolved player's held item can be captured as cubes. */
@Mixin(ItemInHandRenderer.class)
public interface ItemInHandRendererInvoker {
    @Invoker("renderArmWithItem")
    void irons_addon$renderArmWithItem(AbstractClientPlayer player, float partialTick, float pitch, InteractionHand hand,
                                       float swingProgress, ItemStack stack, float equipProgress, PoseStack poseStack,
                                       MultiBufferSource buffers, int packedLight);
}
