package com.iafenvoy.psychic.client.render;

import com.iafenvoy.psychic.entity.SpiritEntity;
import com.iafenvoy.psychic.mixin.AvatarRendererInvoker;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

final class SpiritEntityRenderer extends EntityRenderer<SpiritEntity, SpiritEntityRenderer.State> {
    private static final float BOB_AMPLITUDE = 0.07f;
    private static final float BOB_PERIOD_TICKS = 64f;

    private final ItemModelResolver itemModels;
    private final PlayerModel poseModel;

    SpiritEntityRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.itemModels = context.getItemModelResolver();
        this.poseModel = new PlayerModel(context.bakeLayer(ModelLayers.PLAYER), false);
    }

    @Override
    public @NonNull State createRenderState() {
        return new State();
    }

    @Override
    public void extractRenderState(@NonNull SpiritEntity entity, @NonNull State state, float partialTicks) {
        super.extractRenderState(entity, state, partialTicks);
        SpiritRenderProfile profile = SpiritRenderProfiles.INSTANCE.get(entity.renderProfile());
        if (entity.isWorking()) state.transform = profile.work().orElse(profile.free());
        else state.transform = entity.isFlyingFreely() ? profile.free() : profile.hover();
        state.yaw = Mth.rotLerp(partialTicks, entity.yRotO, entity.getYRot());
        state.alignPose = profile.alignAttack();
        if (state.alignPose) entity.interpolatePoseRotation(partialTicks, state.poseRotation);
        float bobPhase = (state.ageInTicks / BOB_PERIOD_TICKS + (entity.getId() & 15) / 16f) * Mth.TWO_PI;
        state.centerHeight = entity.getBbHeight() * 0.5f + Mth.sin(bobPhase) * BOB_AMPLITUDE;
        ItemStack stack = profile.displayStack(entity.displayItem());
        float blend = entity.backBlend(partialTicks);
        if (blend > 0 && entity.owner() instanceof AbstractClientPlayer owner) {
            Minecraft minecraft = Minecraft.getInstance();
            state.hideItem = blend >= 0.95f && owner == minecraft.getCameraEntity()
                    && minecraft.options.getCameraType().isFirstPerson() && !owner.isSleeping();
            state.backPose = this.backPose(entity, owner, state, profile, partialTicks);
            state.backBlend = blend;
            this.itemModels.updateForLiving(state.item, stack, ItemDisplayContext.NONE, owner);
        } else {
            this.itemModels.updateForNonLiving(state.item, stack, ItemDisplayContext.NONE, entity);
        }
        state.modelCenter = state.item.isEmpty() ? Vec3.ZERO : state.item.getModelBoundingBox().getCenter();
    }

    private Matrix4f backPose(SpiritEntity entity, AbstractClientPlayer owner, State state, SpiritRenderProfile profile, float partialTicks) {
        AvatarRenderer<AbstractClientPlayer> renderer = this.entityRenderDispatcher.getPlayerRenderer(owner);
        AvatarRenderState avatar = renderer.createRenderState();
        renderer.extractRenderState(owner, avatar, partialTicks);
        AvatarRendererInvoker transforms = (AvatarRendererInvoker) renderer;
        Vec3 offset = renderer.getRenderOffset(avatar);
        PoseStack poses = new PoseStack();
        poses.translate(avatar.x - state.x + offset.x, avatar.y - state.y + offset.y, avatar.z - state.z + offset.z);
        Direction bed = avatar.bedOrientation;
        if (avatar.hasPose(Pose.SLEEPING) && bed != null) {
            float head = avatar.eyeHeight - 0.1f;
            poses.translate(-bed.getStepX() * head, 0, -bed.getStepZ() * head);
        }
        // Keep the resource-pack transform in the avatar's torso coordinates.
        poses.scale(avatar.scale, avatar.scale, avatar.scale);
        transforms.psychic$setupRotations(avatar, poses, avatar.bodyRot, avatar.scale);
        poses.scale(-1, -1, 1);
        transforms.psychic$scale(avatar, poses);
        poses.translate(0, -1.501f, 0);
        this.poseModel.setupAnim(avatar);
        this.poseModel.body.translateAndRotate(poses);
        Vec3 slot = entity.backSlotOffset();
        poses.translate(slot.x, slot.y, slot.z);
        profile.backForSlot(entity.backSlot()).apply(poses);
        return poses.last().pose();
    }

    @Override
    protected @NonNull AABB getBoundingBoxForCulling(@NonNull SpiritEntity entity) {
        return super.getBoundingBoxForCulling(entity).inflate(2);
    }

    @Override
    public void submit(State state, @NonNull PoseStack poses, @NonNull SubmitNodeCollector collector, @NonNull CameraRenderState camera) {
        if (!state.isInvisible && !state.hideItem && !state.item.isEmpty()) {
            poses.pushPose();
            if (state.backPose == null) this.applyFlightPose(state, poses);
            else if (state.backBlend >= 1) poses.mulPose(state.backPose);
            else this.blendPoses(state, poses, state.backPose);
            state.item.submit(poses, collector, state.lightCoords, OverlayTexture.NO_OVERLAY, state.outlineColor);
            poses.popPose();
        }
        super.submit(state, poses, collector, camera);
    }

    private void applyFlightPose(State state, PoseStack poses) {
        poses.translate(0, state.centerHeight, 0);
        if (state.alignPose) poses.mulPose(state.poseRotation);
        poses.mulPose(Axis.YP.rotationDegrees(-state.yaw));
        state.transform.apply(poses);
        poses.translate(-state.modelCenter.x, -state.modelCenter.y, -state.modelCenter.z);
    }

    private void blendPoses(State state, PoseStack poses, Matrix4f back) {
        PoseStack airborne = new PoseStack();
        this.applyFlightPose(state, airborne);
        Matrix4f flight = airborne.last().pose();
        float blend = state.backBlend;
        Vector3f position = flight.getTranslation(new Vector3f()).lerp(back.getTranslation(new Vector3f()), blend);
        Quaternionf rotation = flight.getUnnormalizedRotation(new Quaternionf())
                .slerp(back.getUnnormalizedRotation(new Quaternionf()), blend);
        Vector3f scale = flight.getScale(new Vector3f()).lerp(back.getScale(new Vector3f()), blend);
        poses.translate(position.x, position.y, position.z);
        poses.mulPose(rotation);
        poses.scale(scale.x, scale.y, scale.z);
    }

    static final class State extends EntityRenderState {
        final ItemStackRenderState item = new ItemStackRenderState();
        SpiritRenderProfile.Transform transform = SpiritRenderProfile.DEFAULT.hover();
        Vec3 modelCenter = Vec3.ZERO;
        float centerHeight;
        float yaw;
        final Quaternionf poseRotation = new Quaternionf();
        boolean alignPose;
        @Nullable Matrix4f backPose;
        float backBlend;
        boolean hideItem;
    }
}
