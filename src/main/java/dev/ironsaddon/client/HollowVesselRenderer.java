package dev.ironsaddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.ironsaddon.IronsAddon;
import dev.ironsaddon.entity.HollowVesselEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;

import java.util.UUID;

/** The owner's skin, half-transparent, with sculk cracks over it. */
public class HollowVesselRenderer extends LivingEntityRenderer<HollowVesselEntity, PlayerModel<HollowVesselEntity>> {
    private static final ResourceLocation CRACKS = IronsAddon.id("textures/entity/hollow_vessel_cracks.png");
    private static final int BODY_COLOR = FastColor.ARGB32.color(140, 255, 255, 255); // alpha 0.55
    private static final int CRACK_COLOR = FastColor.ARGB32.color(230, 255, 255, 255);

    private final PlayerModel<HollowVesselEntity> wide;
    private final PlayerModel<HollowVesselEntity> slim;

    public HollowVesselRenderer(EntityRendererProvider.Context context) {
        super(context, new PlayerModel<>(context.bakeLayer(ModelLayers.PLAYER), false), 0.3f);
        this.wide = this.model;
        this.slim = new PlayerModel<>(context.bakeLayer(ModelLayers.PLAYER_SLIM), true);
        addLayer(new TranslucentLayer(this, null, BODY_COLOR));
        addLayer(new TranslucentLayer(this, CRACKS, CRACK_COLOR));
    }

    private static PlayerSkin skin(HollowVesselEntity vessel) {
        UUID owner = vessel.getOwnerId();
        if (owner == null) {
            return DefaultPlayerSkin.get(vessel.getUUID());
        }
        var level = Minecraft.getInstance().level;
        return level != null && level.getPlayerByUUID(owner) instanceof AbstractClientPlayer player ? player.getSkin() : DefaultPlayerSkin.get(owner);
    }

    @Override
    public void render(HollowVesselEntity entity, float yaw, float partialTicks, PoseStack poseStack, MultiBufferSource buffer, int light) {
        this.model = skin(entity).model() == PlayerSkin.Model.SLIM ? slim : wide;
        super.render(entity, yaw, partialTicks, poseStack, buffer, light);
    }

    @Override
    public ResourceLocation getTextureLocation(HollowVesselEntity entity) {
        return skin(entity).texture();
    }

    /** The body is drawn by the layers, translucent. */
    @Override
    protected RenderType getRenderType(HollowVesselEntity entity, boolean bodyVisible, boolean translucent, boolean glowing) {
        return null;
    }

    @Override
    protected boolean shouldShowName(HollowVesselEntity entity) {
        return false;
    }

    private static final class TranslucentLayer extends RenderLayer<HollowVesselEntity, PlayerModel<HollowVesselEntity>> {
        private final ResourceLocation texture; // null = the owner's skin
        private final int color;

        TranslucentLayer(RenderLayerParent<HollowVesselEntity, PlayerModel<HollowVesselEntity>> parent, ResourceLocation texture, int color) {
            super(parent);
            this.texture = texture;
            this.color = color;
        }

        @Override
        public void render(PoseStack poseStack, MultiBufferSource buffer, int light, HollowVesselEntity entity,
                           float limbSwing, float limbSwingAmount, float partialTicks, float ageInTicks, float netHeadYaw, float headPitch) {
            ResourceLocation tex = texture != null ? texture : getTextureLocation(entity);
            getParentModel().renderToBuffer(poseStack, buffer.getBuffer(RenderType.entityTranslucent(tex)), light,
                    LivingEntityRenderer.getOverlayCoords(entity, 0), color);
        }
    }
}
