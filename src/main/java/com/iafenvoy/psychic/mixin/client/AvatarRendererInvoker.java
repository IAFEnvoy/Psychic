package com.iafenvoy.psychic.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(AvatarRenderer.class)
public interface AvatarRendererInvoker {
    @Invoker("setupRotations")
    void psychic$setupRotations(AvatarRenderState state, PoseStack poses, float bodyRot, float scale);

    @Invoker("scale")
    void psychic$scale(AvatarRenderState state, PoseStack poses);
}
