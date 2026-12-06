package dev.echoofthedeep.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.echoofthedeep.client.dissolve.DissolveRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.item.Item;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import software.bernie.geckolib.animatable.GeoAnimatable;
import software.bernie.geckolib.renderer.GeoArmorRenderer;

/**
 * GeckoLib armour (Iron's included) draws into Minecraft's global buffer source, not the one it is given, so a
 * dissolved player's armour would be drawn whole over the cubes. While the body is being captured, draw it into the
 * capture instead. The armour layer also calls this for the glint and the trim with their own buffers; GeckoLib would
 * draw the whole armour again for each, so those calls are skipped. GeckoLib 4.9 renders each piece itself and passes
 * no buffer at all: that call is the one to capture.
 */
@Mixin(GeoArmorRenderer.class)
public abstract class GeoArmorRendererMixin {
    @Shadow
    protected Item animatable;

    @SuppressWarnings({"rawtypes", "unchecked"})
    @Inject(method = "renderToBuffer", at = @At("HEAD"), cancellable = true)
    private void echo_of_the_deep$intoCapture(PoseStack poseStack, VertexConsumer buffer, int packedLight, int packedOverlay,
                                         int colour, CallbackInfo ci) {
        MultiBufferSource capture = DissolveRenderer.captureBuffers();
        if (capture == null) {
            return;
        }
        ci.cancel();
        // GeckoLib 4.9 renders the armour piece itself with no buffer; the vanilla layer passes the body buffer.
        if (animatable == null || buffer != null && !DissolveRenderer.isBodyBuffer(buffer)) {
            return;
        }
        GeoArmorRenderer renderer = (GeoArmorRenderer) (Object) this;
        GeoAnimatable item = (GeoAnimatable) animatable;
        float partialTick = Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(true);
        RenderType renderType = renderer.getRenderType(animatable, renderer.getTextureLocation(item), capture, partialTick);
        renderer.defaultRender(poseStack, item, capture, null, capture.getBuffer(renderType), 0, partialTick, packedLight);
        animatable = null;
    }
}
