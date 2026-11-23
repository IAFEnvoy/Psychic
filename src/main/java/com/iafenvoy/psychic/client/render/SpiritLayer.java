package com.iafenvoy.psychic.client.render;

import com.iafenvoy.psychic.data.SpiritVisual;
import com.iafenvoy.psychic.registry.PsychicRegistries;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.NonNull;

import java.util.List;

final class SpiritLayer extends RenderLayer<AvatarRenderState, PlayerModel> {
    SpiritLayer(RenderLayerParent<AvatarRenderState, PlayerModel> renderer) {
        super(renderer);
    }

    @Override
    public void submit(@NonNull PoseStack poses, @NonNull SubmitNodeCollector collector, int light, AvatarRenderState state, float yaw, float pitch) {
        Minecraft minecraft = Minecraft.getInstance();
        if (state.isInvisible || minecraft.level == null || !(minecraft.level.getEntity(state.id) instanceof LivingEntity owner))
            return;
        List<SpiritVisual> spirits = owner.getExistingData(PsychicRegistries.SPIRIT_VISUALS).orElse(List.of());
        for (int index = 0; index < spirits.size(); index++) {
            SpiritVisual spirit = spirits.get(index);
            SpiritRenderProfile profile = SpiritRenderProfiles.INSTANCE.get(spirit.render());
            poses.pushPose();
            this.getParentModel().body.translateAndRotate(poses);
            poses.translate((index - (spirits.size() - 1) / 2.0) * 0.19, 0, index * 0.043);
            profile.back().apply(poses);
            ItemStack stack = profile.displayStack(spirit.stack());
            ItemStackRenderState item = new ItemStackRenderState();
            minecraft.getItemModelResolver().updateForLiving(item, stack, ItemDisplayContext.NONE, owner);
            item.submit(poses, collector, light, OverlayTexture.NO_OVERLAY, state.outlineColor);
            poses.popPose();
        }
    }

}
