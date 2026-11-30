package com.iafenvoy.psychic.entity;

import com.iafenvoy.psychic.registry.PsychicEntityTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.InterpolationHandler;
import net.minecraft.world.entity.projectile.ItemSupplier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

/**
 * A straight-line animation for a material transfer.
 */
public final class MaterialTransferEntity extends Entity implements ItemSupplier {
    private static final EntityDataAccessor<ItemStack> ITEM = SynchedEntityData.defineId(
            MaterialTransferEntity.class, EntityDataSerializers.ITEM_STACK);

    private final InterpolationHandler interpolation = new InterpolationHandler(this, 2);
    private Vec3 start = Vec3.ZERO;
    private Vec3 end = Vec3.ZERO;
    private int duration;

    public MaterialTransferEntity(EntityType<? extends MaterialTransferEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
        this.setNoGravity(true);
    }

    public static int duration(Vec3 from, Vec3 to) {
        return Math.max(6, (int) Math.ceil(from.distanceTo(to) / 0.45));
    }

    public static @Nullable MaterialTransferEntity spawn(ServerLevel level, ItemStack stack, Vec3 from, Vec3 to) {
        MaterialTransferEntity entity = new MaterialTransferEntity(PsychicEntityTypes.MATERIAL_TRANSFER.get(), level);
        entity.start = from;
        entity.end = to;
        entity.duration = duration(from, to);
        entity.setPos(from);
        entity.entityData.set(ITEM, stack.copyWithCount(1));
        return level.addFreshEntity(entity) ? entity : null;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder data) {
        data.define(ITEM, ItemStack.EMPTY);
    }

    @Override
    public @NonNull ItemStack getItem() {
        return this.entityData.get(ITEM);
    }

    @Override
    public void tick() {
        super.tick();
        if (this.level().isClientSide()) {
            this.interpolation.interpolate();
        } else if (this.tickCount <= this.duration) {
            this.setPos(this.start.lerp(this.end, (double) this.tickCount / this.duration));
        } else if (this.tickCount > this.duration + 2) {
            this.discard();
        }
    }

    @Override
    public InterpolationHandler getInterpolation() {
        return this.interpolation;
    }

    @Override
    public boolean hurtServer(@NonNull ServerLevel level, @NonNull DamageSource source, float damage) {
        return false;
    }

    @Override
    protected void readAdditionalSaveData(@NonNull ValueInput input) {
    }

    @Override
    protected void addAdditionalSaveData(@NonNull ValueOutput output) {
    }
}
