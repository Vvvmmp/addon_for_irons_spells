package dev.ironsaddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.ironsaddon.IronsAddon;
import dev.ironsaddon.client.dissolve.DissolveRenderer;
import dev.ironsaddon.item.DeepboundArmorItem;
import io.redspace.ironsspellbooks.entity.armor.GenericCustomArmorRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.model.DefaultedItemGeoModel;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;

/** Deepbound armor: Iron's armor renderer plus the souls behind the ribs glowing in a slow heartbeat. */
public class DeepboundArmorRenderer extends GenericCustomArmorRenderer<DeepboundArmorItem> {
    private static final ResourceLocation MODEL = IronsAddon.id("geo/deepbound_armor.geo.json");
    private static final ResourceLocation TEXTURE = IronsAddon.id("textures/models/armor/deepbound.png");
    private static final ResourceLocation GLOW = IronsAddon.id("textures/models/armor/deepbound_glow.png");
    private static final ResourceLocation ANIMATION = IronsAddon.id("animations/deepbound_armor.animation.json");

    public DeepboundArmorRenderer() {
        super(new DefaultedItemGeoModel<DeepboundArmorItem>(IronsAddon.id("deepbound_armor")) {
            @Override
            public ResourceLocation getModelResource(DeepboundArmorItem animatable) {
                return MODEL;
            }

            @Override
            public ResourceLocation getTextureResource(DeepboundArmorItem animatable) {
                return TEXTURE;
            }

            @Override
            public ResourceLocation getAnimationResource(DeepboundArmorItem animatable) {
                return ANIMATION;
            }
        });
        addRenderLayer(new GeoRenderLayer<>(this) {
            @Override
            public void render(PoseStack poseStack, DeepboundArmorItem animatable, BakedGeoModel bakedModel, RenderType renderType,
                               MultiBufferSource bufferSource, VertexConsumer buffer, float partialTick,
                               int packedLight, int packedOverlay) {
                RenderType glow = RenderType.eyes(GLOW);
                int value = (int) (255 * heartbeat(partialTick));
                getRenderer().reRender(bakedModel, poseStack, bufferSource, animatable, glow, bufferSource.getBuffer(glow),
                        partialTick, 0xF000F0, OverlayTexture.NO_OVERLAY, FastColor.ARGB32.color(255, value, value, value));
            }
        });
    }

    /**
     * GeckoLib draws armour into Minecraft's global buffer source, not the one it is given. While a dissolved body is
     * being captured for its cubes, draw into the capture instead. The armour layer also calls this for the glint
     * and the trim with their own buffers; GeckoLib would draw the whole armour again for each, the capture skips them.
     */
    @Override
    public void renderToBuffer(PoseStack poseStack, VertexConsumer buffer, int packedLight, int packedOverlay, int colour) {
        MultiBufferSource capture = DissolveRenderer.captureBuffers();
        if (capture == null) {
            super.renderToBuffer(poseStack, buffer, packedLight, packedOverlay, colour);
            return;
        }
        if (animatable == null || !DissolveRenderer.isBodyBuffer(buffer)) {
            return;
        }
        float partialTick = Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(true);
        RenderType renderType = getRenderType(animatable, getTextureLocation(animatable), capture, partialTick);
        defaultRender(poseStack, animatable, capture, null, capture.getBuffer(renderType), 0, partialTick, packedLight);
        animatable = null;
    }

    @Override
    public void renderRecursively(PoseStack poseStack, DeepboundArmorItem animatable, GeoBone bone, RenderType renderType,
                                  MultiBufferSource bufferSource, VertexConsumer buffer, boolean isReRender,
                                  float partialTick, int packedLight, int packedOverlay, int colour) {
        String name = bone.getName();
        if (name.startsWith("flap") || name.startsWith("tatter")) {
            bone.setRotX(clothSwing(name, partialTick));
        } else if (name.startsWith("sleeve")) {
            // slim (Alex) arms are 3 px wide: pull the sleeve in towards the body side
            boolean slim = currentEntity instanceof AbstractClientPlayer player && player.getSkin().model() == PlayerSkin.Model.SLIM;
            bone.setScaleX(slim ? 0.75f : 1f);
        }
        super.renderRecursively(poseStack, animatable, bone, renderType, bufferSource, buffer, isReRender, partialTick, packedLight, packedOverlay, colour);
    }

    /**
     * Loose cloth follows the walk: the front flap is pushed by whichever leg is forward, the back flap by the one behind
     * and trails when running, strips on the legs lag behind their leg. Positive = bottom swung forward, as for GeckoLib leg bones.
     */
    private float clothSwing(String name, float partialTick) {
        float right = baseModel == null ? 0 : -baseModel.rightLeg.xRot;
        float left = baseModel == null ? 0 : -baseModel.leftLeg.xRot;
        float speed = currentEntity instanceof LivingEntity living ? living.walkAnimation.speed(partialTick) : 0;
        float time = (currentEntity == null ? 0 : currentEntity.tickCount) + partialTick;
        float sway = Mth.sin(time * 0.08f + name.length()) * 0.05f;
        return switch (name) {
            case "flapFront" -> Math.max(0, Math.max(right, left)) * 0.9f + sway;
            case "flapBack" -> Math.min(0, Math.min(right, left)) * 0.9f - speed * 0.45f - sway;
            case "tatterR" -> -right * 0.6f - speed * 0.3f + sway;
            case "tatterL" -> -left * 0.6f - speed * 0.3f - sway;
            default -> 0;
        };
    }

    /** Two quick beats, then a rest, like the warden's heart; never fully dark. */
    private static float heartbeat(float partialTick) {
        var player = Minecraft.getInstance().player;
        float t = ((player == null ? 0 : player.tickCount) + partialTick) % 40f;
        float beat = Math.max(pulse(t, 0), pulse(t, 7));
        return 0.35f + 0.65f * beat;
    }

    private static float pulse(float t, float start) {
        float x = t - start;
        return x < 0 || x > 10 ? 0 : Mth.sin(x / 10f * Mth.PI);
    }
}
