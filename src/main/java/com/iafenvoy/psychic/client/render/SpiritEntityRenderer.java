package com.iafenvoy.psychic.client.render;

import com.iafenvoy.psychic.entity.SpiritEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.jspecify.annotations.NonNull;

final class SpiritEntityRenderer extends EntityRenderer<SpiritEntity, SpiritEntityRenderer.State> {
    private static final float BOB_AMPLITUDE = 0.07f;
    private static final float BOB_PERIOD_TICKS = 64f;

    private final ItemModelResolver itemModels;

    SpiritEntityRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.itemModels = context.getItemModelResolver();
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public void extractRenderState(SpiritEntity entity, State state, float partialTicks) {
        super.extractRenderState(entity, state, partialTicks);
        SpiritRenderProfile profile = SpiritRenderProfiles.INSTANCE.get(entity.renderProfile());
        if (entity.isWorking()) state.transform = profile.work().orElse(profile.free());
        else state.transform = entity.isFlyingFreely() ? profile.free() : profile.hover();
        state.yaw = Mth.rotLerp(partialTicks, entity.yRotO, entity.getYRot());
        state.alignPose = profile.alignAttack();
        if (state.alignPose) entity.interpolatePoseRotation(partialTicks, state.poseRotation);
        float bobPhase = (state.ageInTicks / BOB_PERIOD_TICKS + (entity.getId() & 15) / 16f) * Mth.TWO_PI;
        state.centerHeight = entity.getBbHeight() * 0.5f + Mth.sin(bobPhase) * BOB_AMPLITUDE;
        this.itemModels.updateForNonLiving(state.item, profile.displayStack(entity.displayItem()), ItemDisplayContext.NONE, entity);
        state.modelCenter = state.item.isEmpty() ? Vec3.ZERO : state.item.getModelBoundingBox().getCenter();
    }

    @Override
    protected @NonNull AABB getBoundingBoxForCulling(SpiritEntity entity) {
        return super.getBoundingBoxForCulling(entity).inflate(2);
    }

    @Override
    public void submit(State state, @NonNull PoseStack poses, @NonNull SubmitNodeCollector collector, @NonNull CameraRenderState camera) {
        if (!state.isInvisible && !state.item.isEmpty()) {
            poses.pushPose();
            poses.translate(0, state.centerHeight, 0);
            if (state.alignPose) poses.mulPose(state.poseRotation);
            poses.mulPose(Axis.YP.rotationDegrees(-state.yaw));
            state.transform.apply(poses);
            poses.translate(-state.modelCenter.x, -state.modelCenter.y, -state.modelCenter.z);
            state.item.submit(poses, collector, state.lightCoords, OverlayTexture.NO_OVERLAY, state.outlineColor);
            poses.popPose();
        }
        super.submit(state, poses, collector, camera);
    }

    static final class State extends EntityRenderState {
        final ItemStackRenderState item = new ItemStackRenderState();
        SpiritRenderProfile.Transform transform = SpiritRenderProfile.DEFAULT.hover();
        Vec3 modelCenter = Vec3.ZERO;
        float centerHeight;
        float yaw;
        final Quaternionf poseRotation = new Quaternionf();
        boolean alignPose;
    }
}
