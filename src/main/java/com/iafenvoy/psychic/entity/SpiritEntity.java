package com.iafenvoy.psychic.entity;

import com.iafenvoy.psychic.Psychic;
import com.iafenvoy.psychic.api.SpiritContext;
import com.iafenvoy.psychic.api.SpiritTarget;
import com.iafenvoy.psychic.api.TaskExecution;
import com.iafenvoy.psychic.api.TaskPolicy;
import com.iafenvoy.psychic.data.SpiritBehavior;
import com.iafenvoy.psychic.data.SpiritState.Pose;
import com.iafenvoy.psychic.registry.PsychicDataComponents;
import com.iafenvoy.psychic.runtime.SpiritProgression;
import com.iafenvoy.psychic.runtime.task.SpiritTasks;
import com.iafenvoy.psychic.runtime.task.TaskScheduler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.navigation.FlyingPathNavigation;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.util.*;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Holds the original item while the companion is flying or mounted.
 */
public final class SpiritEntity extends PathfinderMob {
    private static final EntityDataAccessor<ItemStack> ITEM = SynchedEntityData.defineId(SpiritEntity.class, EntityDataSerializers.ITEM_STACK);
    private static final EntityDataAccessor<String> PROFILE = SynchedEntityData.defineId(SpiritEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Byte> RENDER_POSE = SynchedEntityData.defineId(SpiritEntity.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Vector3fc> POSE_DIRECTION = SynchedEntityData.defineId(SpiritEntity.class, EntityDataSerializers.VECTOR3);
    private static final EntityDataAccessor<Integer> OWNER_ID = SynchedEntityData.defineId(SpiritEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> BACK_SLOT = SynchedEntityData.defineId(SpiritEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> BACK_COUNT = SynchedEntityData.defineId(SpiritEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> BACK_BLEND = SynchedEntityData.defineId(SpiritEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Boolean> MOUNTED = SynchedEntityData.defineId(SpiritEntity.class, EntityDataSerializers.BOOLEAN);
    private static final byte HOVERING = 0;
    private static final byte FLYING = 1;
    private static final byte WORKING = 2;
    private static final Identifier DEFAULT_PROFILE = Psychic.id("default");
    private static final Identifier HOVER_TASK = Psychic.id("hover");
    private static final Identifier FREE_TASK = Psychic.id("free");
    private static final double ARRIVAL_RADIUS = 0.52;
    private static final double OWNER_APPROACH_DISTANCE = 1.8;

    private ItemStack stack = ItemStack.EMPTY;
    private @Nullable LivingEntity owner;
    private final TaskScheduler tasks = new TaskScheduler();
    private final WorkGoal workGoal = new WorkGoal();
    private int workPriority;
    private boolean workRegistered;
    private boolean rebindingWork;
    private Pose idlePose = Pose.BACK;
    private final Quaternionf targetPoseRotation = new Quaternionf();
    private final Quaternionf previousPoseRotation = new Quaternionf();
    private final Quaternionf poseRotation = new Quaternionf();
    private boolean restingFlight;
    private @Nullable Pose paidFlightPose;
    private @Nullable BackFlight backFlight;
    private float previousBackBlend;
    private float backBlend;

    public SpiritEntity(EntityType<? extends SpiritEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
        this.setNoGravity(true);
        this.setPersistenceRequired();
    }

    @Override
    protected @NonNull PathNavigation createNavigation(@NonNull Level level) {
        return new FlyingPathNavigation(this, level);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.@NonNull Builder data) {
        super.defineSynchedData(data);
        data.define(ITEM, ItemStack.EMPTY);
        data.define(PROFILE, DEFAULT_PROFILE.toString());
        data.define(RENDER_POSE, HOVERING);
        data.define(POSE_DIRECTION, new Vector3f());
        data.define(OWNER_ID, -1);
        data.define(BACK_SLOT, 0);
        data.define(BACK_COUNT, 1);
        data.define(BACK_BLEND, 0f);
        data.define(MOUNTED, false);
    }

    public ItemStack displayItem() {
        return this.entityData.get(ITEM);
    }

    public ItemStack stack() {
        return this.stack;
    }

    public void setStack(ItemStack stack) {
        this.stack = stack;
        this.syncDisplayItem();
    }

    public static ItemStack displayCopy(ItemStack stack) {
        if (stack.isEmpty()) return ItemStack.EMPTY;
        ItemStack copy = stack.copy();
        copy.remove(PsychicDataComponents.SPIRIT_DATA);
        return copy;
    }

    private void syncDisplayItem() {
        ItemStack display = displayCopy(this.stack);
        if (!ItemStack.matches(this.displayItem(), display)) this.entityData.set(ITEM, display);
    }

    public Identifier renderProfile() {
        return Identifier.parse(this.entityData.get(PROFILE));
    }

    public boolean isFlyingFreely() {
        return this.entityData.get(RENDER_POSE) == FLYING;
    }

    private final java.util.List<Goal> passiveGoals = new java.util.ArrayList<>();
    private int passiveRank;

    private void refreshPassiveGoals(ServerLevel level) {
        var target = new SpiritTarget.Carried(this.stack);
        int rank = SpiritProgression.rank(level, target);
        if (rank == this.passiveRank) return;
        this.passiveRank = rank;
        this.passiveGoals.forEach(this.goalSelector::removeGoal);
        this.passiveGoals.clear();
        List<Holder.Reference<SpiritBehavior>> passive = SpiritTasks.definitions(level, target).stream()
                .filter(entry -> entry.value().kind() == TaskPolicy.Kind.PASSIVE && entry.value().policy().minimumLevel() <= rank)
                .sorted(Comparator.comparingInt(entry -> entry.value().policy().priority())).toList();
        for (Holder.Reference<SpiritBehavior> entry : passive) {
            if (!SpiritTasks.requirements(level, target, entry.value())) continue;
            Goal goal = entry.value().action().createGoal(this);
            if (goal != null) {
                this.passiveGoals.add(goal);
                this.goalSelector.addGoal(entry.value().policy().priority(), goal);
            }
        }
    }

    public void initialize(LivingEntity player, int slot, int count, Identifier profile, Pose pose) {
        this.owner = player;
        this.entityData.set(OWNER_ID, player.getId());
        this.setBackSlot(slot, count);
        this.setIdlePose(pose);
        this.updateDisplay(profile);
        this.refreshPassiveGoals((ServerLevel) player.level());
        if (player instanceof ServerPlayer && pose == Pose.BACK) {
            this.entityData.set(MOUNTED, true);
            this.setNoAi(true);
            this.entityData.set(BACK_BLEND, 1f);
            this.snapTo(player.position().add(this.mountOffset(player)), player.yBodyRot, 0);
            return;
        }
        Vec3 anchor = this.anchor(player);
        double angle = Math.toRadians(player.getYRot() + 20 + 55 * slot);
        this.snapTo(this.clearPath(anchor, anchor.add(-Math.sin(angle) * 1.6, 0, Math.cos(angle) * 1.6)),
                player.getYRot(), 0);
    }

    public @Nullable LivingEntity owner() {
        if (!this.level().isClientSide()) return this.owner;
        return this.level().getEntity(this.entityData.get(OWNER_ID)) instanceof LivingEntity living ? living : null;
    }

    public boolean isMounted() {
        return this.entityData.get(MOUNTED);
    }

    public boolean isRestingFlight() {
        return this.restingFlight;
    }

    public void setBackSlot(int slot, int count) {
        this.entityData.set(BACK_SLOT, slot);
        this.entityData.set(BACK_COUNT, count);
    }

    public int backSlot() {
        return this.entityData.get(BACK_SLOT);
    }

    public Vec3 backSlotOffset() {
        if (this.entityData.get(BACK_COUNT) == 1) return Vec3.ZERO;
        int slot = this.backSlot();
        int row = slot / 2;
        int side = slot % 2 == 0 ? 1 : -1;
        return new Vec3(side * (0.11 + row * 0.14), row * 0.22, slot * 0.032);
    }

    public float backBlend(float partialTicks) {
        return this.tickCount == 0 ? this.entityData.get(BACK_BLEND)
                : Mth.lerp(partialTicks, this.previousBackBlend, this.backBlend);
    }

    private Vec3 mountOffset(LivingEntity player) {
        Vec3 slot = this.backSlotOffset();
        Vec3 forward = Vec3.directionFromRotation(0, player.yBodyRot);
        Vec3 across = new Vec3(forward.z, 0, -forward.x);
        return forward.scale(-0.28 - slot.z).add(across.scale(slot.x))
                .add(0, player.getBbHeight() * 0.76 - slot.y - this.getBbHeight() / 2, 0);
    }

    private void tickFlightMana(ServerLevel level) {
        if (this.idlePose == Pose.BACK) {
            this.paidFlightPose = null;
            this.restingFlight = false;
            return;
        }
        boolean mounted = this.isMounted();
        if (this.hasTasks() || (this.restingFlight && !mounted)) return;
        Identifier task = this.idlePose == Pose.HOVER ? HOVER_TASK : FREE_TASK;
        boolean starting = mounted || this.paidFlightPose != this.idlePose;
        boolean paid = SpiritProgression.maintainFlight(level, new SpiritTarget.Carried(this.stack), task, starting, !mounted);
        this.restingFlight = !paid;
        this.paidFlightPose = paid ? this.idlePose : null;
    }

    private boolean tickBackFlight(LivingEntity player) {
        boolean mounted = this.isMounted();
        boolean needsBack = (this.idlePose == Pose.BACK || this.restingFlight) && !this.hasTasks();
        if (this.backFlight != null && this.backFlight.landing != needsBack) {
            this.backFlight = new BackFlight(player, needsBack);
        } else if (this.backFlight == null && mounted != needsBack) {
            this.backFlight = new BackFlight(player, needsBack);
        }
        if (this.backFlight != null) {
            if (mounted) this.setPos(player.position().add(this.mountOffset(player)));
            if (this.backFlight.tick(player)) {
                this.entityData.set(MOUNTED, this.backFlight.landing);
                this.backFlight = null;
            } else if (mounted && this.backFlight.startOffset != null) this.entityData.set(MOUNTED, false);
            return true;
        }
        if (!mounted) return false;
        this.setPos(player.position().add(this.mountOffset(player)));
        return true;
    }

    private final class BackFlight {
        private static final int DURATION = 20;
        private final boolean landing;
        private final FlightRoute route = SpiritEntity.this.flightRoute();
        private final Vec3 forward;
        private final Vec3 across;
        private float initialBlend;
        private @Nullable Vec3 startOffset;
        private double sideArc;
        private int elapsed;
        private int blockedTicks;

        BackFlight(LivingEntity player, boolean landing) {
            this.landing = landing;
            this.forward = Vec3.directionFromRotation(0, player.yBodyRot);
            this.across = new Vec3(this.forward.z, 0, -this.forward.x);
            this.initialBlend = SpiritEntity.this.entityData.get(BACK_BLEND);
        }

        boolean tick(LivingEntity player) {
            SpiritEntity entity = SpiritEntity.this;
            Vec3 slot = entity.backSlotOffset();
            Vec3 front = this.forward.scale(1.6 + slot.y * 2).add(this.across.scale(slot.x * 3))
                    .add(0, player.getEyeHeight() - 0.55, 0);
            Vec3 end = this.landing ? entity.mountOffset(player) : front;
            if (this.startOffset == null) {
                if (this.landing && entity.distanceToSqr(player) > 25) {
                    this.route.moveToward(player.position().add(front), 0.55);
                    return false;
                }
                Vec3 from = entity.position().subtract(player.position());
                double preferredSide = entity.backSlot() % 2 == 0 ? 1 : -1;
                for (double side : new double[]{0, preferredSide * 1.05, -preferredSide * 1.05}) {
                    if (this.clearArc(player, from, end, side)) {
                        this.startOffset = from;
                        this.sideArc = side;
                        break;
                    }
                }
                if (this.startOffset == null) return false;
            }
            double t = (this.elapsed + 1.0) / DURATION;
            Vec3 next = this.point(player, this.startOffset, end, this.sideArc, smoothStep((float) t));
            this.route.moveToward(next, 0.55);
            if (entity.position().distanceToSqr(next) > 0.01) {
                if (++this.blockedTicks >= 8) {
                    this.startOffset = null;
                    this.elapsed = 0;
                    this.blockedTicks = 0;
                    this.initialBlend = entity.entityData.get(BACK_BLEND);
                }
                return false;
            }
            this.blockedTicks = 0;
            this.elapsed++;
            float blend = this.landing
                    ? Mth.lerp(smoothStep((float) ((t - 0.65) / 0.35)), this.initialBlend, 1f)
                    : this.initialBlend * (1 - smoothStep((float) (t / 0.35)));
            entity.entityData.set(BACK_BLEND, blend);
            return this.elapsed == DURATION;
        }

        private boolean clearArc(LivingEntity player, Vec3 from, Vec3 end, double side) {
            for (int sample = 1; sample <= 8; sample++) {
                if (!SpiritEntity.this.canOccupy(this.point(player, from, end, side, sample / 8.0))) return false;
            }
            return true;
        }

        private Vec3 point(LivingEntity player, Vec3 from, Vec3 end, double side, double t) {
            double u = 1 - t;
            double lift = side == 0 ? Math.max(player.getBbHeight() + 0.9, Math.max(from.y, end.y))
                    : Math.max(from.y, end.y) + 0.2;
            Vec3 bend = this.across.scale(side);
            Vec3 first = new Vec3(from.x, lift, from.z).add(bend);
            Vec3 second = new Vec3(end.x, lift, end.z).add(bend);
            return player.position().add(from.scale(u * u * u)).add(first.scale(3 * u * u * t))
                    .add(second.scale(3 * u * t * t)).add(end.scale(t * t * t));
        }

        private static float smoothStep(float value) {
            float t = Mth.clamp(value, 0f, 1f);
            return t * t * (3 - 2 * t);
        }
    }

    private Vec3 anchor(LivingEntity player) {
        return player.getEyePosition().add(0, -0.38 - this.getBbHeight() / 2, 0);
    }

    public void updateDisplay(Identifier profile) {
        this.entityData.set(PROFILE, profile.toString());
        this.syncDisplayItem();
    }

    public void setIdlePose(Pose pose) {
        this.idlePose = pose;
        this.refreshRenderPose();
    }

    private void refreshRenderPose() {
        byte pose = this.tasks.hasWork(TaskExecution.WORK) ? WORKING : this.idlePose == Pose.FREE ? FLYING : HOVERING;
        this.entityData.set(RENDER_POSE, pose);
    }

    public boolean isWorking() {
        return this.entityData.get(RENDER_POSE) == WORKING;
    }

    public boolean hasTasks() {
        return this.tasks.hasWork();
    }

    private void refreshPoseDirection() {
        Vec3 direction = this.tasks.running(TaskExecution.WORK).map(TaskExecution::poseDirection)
                .orElseGet(() -> this.tasks.nextExecution(TaskExecution.WORK)
                        .map(TaskExecution::departurePoseDirection).orElse(Vec3.ZERO));
        this.entityData.set(POSE_DIRECTION, direction.toVector3f());
    }

    public void interpolatePoseRotation(float partialTicks, Quaternionf result) {
        this.previousPoseRotation.slerp(this.poseRotation, partialTicks, result);
    }

    private void tickPoseRotation() {
        this.previousPoseRotation.set(this.poseRotation);
        Vector3fc direction = this.entityData.get(POSE_DIRECTION);
        if (direction.lengthSquared() == 0) this.targetPoseRotation.identity();
        else this.targetPoseRotation.rotationTo(0, -1, 0, direction.x(), direction.y(), direction.z());
        this.poseRotation.slerp(this.targetPoseRotation, 0.42f);
    }

    public boolean isWorkingOn(Identifier task) {
        return this.tasks.contains(task);
    }

    public void cancel(Identifier task) {
        this.tasks.cancel(task);
        this.refreshRenderPose();
    }

    public void cancelTasks() {
        this.tasks.cancelAll();
        this.refreshRenderPose();
    }

    public boolean submit(SpiritContext.Task task, TaskExecution execution) {
        if (!(this.level() instanceof ServerLevel level) || !execution.channel().equals(TaskExecution.WORK))
            return false;
        if (!this.tasks.submit(task, execution, level.getGameTime())) return false;
        this.refreshRenderPose();
        this.refreshPoseDirection();
        return true;
    }

    public long cooldownEnd(Identifier id, long now) {
        return this.tasks.cooldownEnd(id, now);
    }

    public Optional<TaskScheduler.Snapshot> foregroundTask() {
        return this.tasks.foreground();
    }

    public boolean flyTo(SpiritContext context, double range, Supplier<@Nullable Vec3> destination, Consumer<Boolean> completed) {
        return range > 0 && Double.isFinite(range) && SpiritTasks.submit(context, new Flight(range, destination, completed));
    }

    public FlightLeg flightLeg(double range, Supplier<@Nullable Vec3> destination) {
        return new FlightLeg(range, destination);
    }

    public FlightLeg returnToOwner(double range) {
        LivingEntity owner = this.owner;
        if (owner == null) throw new IllegalStateException("Spirit has no owner to return to");
        List<Vec3> offsets = this.ownerApproachOffsets(owner);
        return this.flightLeg(range, () -> this.ownerApproach(owner, offsets));
    }

    private List<Vec3> ownerApproachOffsets(LivingEntity owner) {
        Direction facing = Direction.fromYRot(owner.getYRot());
        Vec3 side = facing.getClockWise().getUnitVec3().scale(OWNER_APPROACH_DISTANCE);
        if (this.position().subtract(owner.position()).dot(side) < 0) side = side.reverse();
        Vec3 back = facing.getOpposite().getUnitVec3().scale(OWNER_APPROACH_DISTANCE);
        return List.of(side, side.reverse(), back, back.reverse());
    }

    private @Nullable Vec3 ownerApproach(LivingEntity owner, List<Vec3> offsets) {
        double halfHeight = this.getBbHeight() / 2;
        Vec3 waist = owner.position().add(0, Math.max(owner.getBbHeight() / 2, halfHeight), 0);
        for (Vec3 offset : offsets) {
            Vec3 center = waist.add(offset);
            Vec3 destination = center.add(0, -halfHeight, 0);
            if (this.canOccupy(destination) && this.clearPath(waist, center).equals(center)) return destination;
        }
        return null;
    }

    @Override
    public void tick() {
        if (this.level() instanceof ServerLevel level) {
            LivingEntity player = this.owner;
            if (player == null || player.level() != level || player.isRemoved() || !player.isAlive() || player.isSpectator()
                    || this.stack.isEmpty()) {
                this.cancelTasks();
                this.discard();
                return;
            }
            this.setInvisible(player.isInvisible());
            if (this.tickCount % 20 == 0) this.refreshPassiveGoals(level);
            this.tasks.expire(level.getGameTime());
            if (player instanceof ServerPlayer) {
                this.tickFlightMana(level);
                this.setNoAi(this.tickBackFlight(player));
            }
            int priority = this.tasks.priority(TaskExecution.WORK);
            boolean work = this.tasks.hasWork(TaskExecution.WORK);
            if (work != this.workRegistered || work && priority != this.workPriority) {
                this.rebindingWork = true;
                this.goalSelector.removeGoal(this.workGoal);
                this.rebindingWork = false;
                if (work) this.goalSelector.addGoal(priority, this.workGoal);
                this.workRegistered = work;
                this.workPriority = priority;
            }
        }
        super.tick();
        if (this.level().isClientSide()) {
            this.tickPoseRotation();
            this.previousBackBlend = this.tickCount <= 1 ? this.entityData.get(BACK_BLEND) : this.backBlend;
            this.backBlend = this.entityData.get(BACK_BLEND);
        } else {
            this.refreshRenderPose();
            this.refreshPoseDirection();
        }
    }

    public Goal followGoal() {
        return new FollowGoal();
    }

    public Goal wanderGoal() {
        return new WanderGoal();
    }

    private void moveToward(Vec3 destination, double speed) {
        Vec3 difference = destination.subtract(this.position());
        if (difference.horizontalDistanceSqr() > 0.01)
            this.setYRot((float) (Mth.atan2(-difference.x, difference.z) * Mth.RAD_TO_DEG));
        double distance = difference.length();
        this.setPos(distance <= speed ? destination : this.position().add(difference.scale(speed / distance)));
    }

    private Vec3 clearPath(Vec3 from, Vec3 to) {
        if (from.distanceToSqr(to) < 0.000001) return to;
        BlockHitResult hit = this.level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        if (hit.getType() == HitResult.Type.MISS) return to;
        double distance = Math.max(0, from.distanceTo(hit.getLocation()) - 0.23);
        return from.add(to.subtract(from).normalize().scale(distance));
    }

    @Override
    public void travel(@NonNull Vec3 input) {
    }

    public boolean canFlyDirectly(Vec3 destination) {
        Vec3 halfHeight = new Vec3(0, this.getBbHeight() / 2, 0);
        Vec3 center = this.position().add(halfHeight);
        return this.canOccupy(destination) && this.clearPath(center, destination.add(halfHeight)).equals(destination.add(halfHeight));
    }

    public boolean canOccupy(Vec3 destination) {
        return this.level().hasChunkAt(BlockPos.containing(destination))
                && this.level().noBlockCollision(this, this.getBoundingBox().move(destination.subtract(this.position())));
    }

    public boolean canFlyStep(Vec3 displacement) {
        return this.clipFlightStep(displacement).distanceToSqr(displacement) < 1.0E-8;
    }

    public Vec3 flyStep(Vec3 displacement) {
        Vec3 before = this.position();
        Vec3 movement = this.clipFlightStep(displacement);
        if (movement.lengthSqr() > 1.0E-8) this.moveToward(before.add(movement), movement.length() + 1.0E-8);
        return movement;
    }

    private Vec3 clipFlightStep(Vec3 displacement) {
        if (!this.level().hasChunkAt(BlockPos.containing(this.position().add(displacement)))) return Vec3.ZERO;
        return collideBoundingBox(this, displacement, this.getBoundingBox(), this.level(), List.of());
    }

    public FlightRoute flightRoute() {
        return new FlightRoute();
    }

    @Override
    public boolean hurtServer(@NonNull ServerLevel level, @NonNull DamageSource source, float damage) {
        return false;
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    private abstract static class MovementGoal extends Goal {
        MovementGoal() {
            this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
        }

        @Override
        public boolean requiresUpdateEveryTick() {
            return true;
        }
    }

    private final class WorkGoal extends MovementGoal {
        @Override
        public boolean canUse() {
            return SpiritEntity.this.tasks.hasWork(TaskExecution.WORK);
        }

        @Override
        public void tick() {
            SpiritEntity.this.tasks.tick(TaskExecution.WORK, SpiritEntity.this.level().getGameTime());
        }

        @Override
        public void stop() {
            if (!SpiritEntity.this.rebindingWork) SpiritEntity.this.tasks.pause(TaskExecution.WORK);
        }

        @Override
        public boolean isInterruptable() {
            return SpiritEntity.this.tasks.interruptible(TaskExecution.WORK);
        }
    }

    private final class FollowGoal extends MovementGoal {
        private static final double MAX_SPEED = 0.4;
        private static final double ACCELERATION = 0.05;
        private static final double DECELERATION = 0.08;
        private static final double BRAKING_DISTANCE = 1.5;
        private static final double ARRIVAL_DISTANCE = 0.03;

        private double speed;
        private boolean arrived;
        private FlightRoute route = SpiritEntity.this.flightRoute();
        private List<Vec3> offsets = List.of();

        @Override
        public boolean canUse() {
            LivingEntity player = SpiritEntity.this.owner;
            return player != null && SpiritEntity.this.distanceToSqr(player) > 16;
        }

        @Override
        public boolean canContinueToUse() {
            return SpiritEntity.this.owner != null && !this.arrived;
        }

        @Override
        public void start() {
            this.speed = 0;
            this.arrived = false;
            this.route = SpiritEntity.this.flightRoute();
            LivingEntity player = SpiritEntity.this.owner;
            if (player != null) this.offsets = SpiritEntity.this.ownerApproachOffsets(player);
        }

        @Override
        public void tick() {
            LivingEntity player = SpiritEntity.this.owner;
            if (player == null) return;
            Vec3 destination = SpiritEntity.this.ownerApproach(player, this.offsets);
            if (destination == null) {
                this.speed = 0;
                return;
            }
            if (SpiritEntity.this.distanceToSqr(player) > 144) {
                SpiritEntity.this.snapTo(destination, SpiritEntity.this.getYRot(), 0);
                this.speed = 0;
                this.arrived = true;
                return;
            }
            double remaining = SpiritEntity.this.position().distanceTo(destination);
            double desiredSpeed = MAX_SPEED * Math.min(1, remaining / BRAKING_DISTANCE);
            this.speed += Mth.clamp(desiredSpeed - this.speed, -DECELERATION, ACCELERATION);
            this.route.moveToward(destination, this.speed);
            this.arrived = SpiritEntity.this.position().distanceToSqr(destination) <= ARRIVAL_DISTANCE * ARRIVAL_DISTANCE;
        }
    }

    private final class WanderGoal extends MovementGoal {
        private Vec3 destination = Vec3.ZERO;
        private long nextMove;
        private int remaining;

        @Override
        public boolean canUse() {
            LivingEntity player = SpiritEntity.this.owner;
            if (player == null || SpiritEntity.this.idlePose != Pose.FREE || SpiritEntity.this.level().getGameTime() < this.nextMove)
                return false;
            this.nextMove = SpiritEntity.this.level().getGameTime() + 25 + SpiritEntity.this.random.nextInt(35);
            Vec3 anchor = SpiritEntity.this.anchor(player);
            double angle = SpiritEntity.this.random.nextDouble() * Math.TAU;
            double radius = 1.65 + SpiritEntity.this.random.nextDouble() * 1.1;
            Vec3 point = anchor.add(Math.cos(angle) * radius, SpiritEntity.this.random.nextDouble() * 0.8 - 0.4, Math.sin(angle) * radius);
            this.destination = SpiritEntity.this.clearPath(SpiritEntity.this.position(), point);
            return this.destination.distanceToSqr(SpiritEntity.this.position()) > 0.25;
        }

        @Override
        public void start() {
            this.remaining = 30;
        }

        @Override
        public boolean canContinueToUse() {
            return SpiritEntity.this.idlePose == Pose.FREE && this.remaining > 0
                    && this.destination.distanceToSqr(SpiritEntity.this.position()) > 0.03;
        }

        @Override
        public void tick() {
            this.remaining--;
            SpiritEntity.this.moveToward(SpiritEntity.this.clearPath(SpiritEntity.this.position(), this.destination), 0.16);
        }
    }

    public enum FlightProgress {MOVING, ARRIVED, FAILED}

    public final class FlightRoute {
        private static final int REPATH_INTERVAL = 5;
        private static final int MAX_PATH_LENGTH = 24;
        private @Nullable Path path;
        private @Nullable BlockPos goal;
        private long nextPlan;

        public Vec3 moveToward(Vec3 destination, double speed) {
            SpiritEntity entity = SpiritEntity.this;
            Vec3 straight = this.step(destination, speed);
            if (entity.canFlyStep(straight) && entity.canFlyDirectly(destination)) {
                this.path = null;
                return entity.flyStep(straight);
            }
            BlockPos target = BlockPos.containing(destination);
            long now = entity.level().getGameTime();
            if (now >= this.nextPlan && (this.path == null || this.path.isDone() || !Objects.equals(target, this.goal))) {
                this.goal = target;
                this.nextPlan = now + REPATH_INTERVAL;
                this.path = entity.getNavigation().createPath(target, 0, MAX_PATH_LENGTH);
            }
            if (this.path != null && !this.path.isDone()) {
                Vec3 waypoint = this.nodePosition();
                while (entity.position().distanceToSqr(waypoint) <= 0.06) {
                    this.path.advance();
                    if (this.path.isDone()) return entity.flyStep(straight);
                    waypoint = this.nodePosition();
                }
                if (entity.canFlyStep(this.step(waypoint, speed))) return entity.flyStep(this.step(waypoint, speed));
                this.path = null;
            }
            return entity.flyStep(straight);
        }

        private Vec3 nodePosition() {
            return this.path.getNextNodePos().getCenter().add(0, -SpiritEntity.this.getBbHeight() / 2, 0);
        }

        private Vec3 step(Vec3 destination, double speed) {
            Vec3 offset = destination.subtract(SpiritEntity.this.position());
            return offset.lengthSqr() <= speed * speed ? offset : offset.normalize().scale(speed);
        }
    }

    public final class FlightLeg {
        private final double rangeSquared;
        private final Supplier<@Nullable Vec3> destination;
        private final int duration;
        private final FlightRoute route = SpiritEntity.this.flightRoute();
        private int ticks;

        private FlightLeg(double range, Supplier<@Nullable Vec3> destination) {
            if (range <= 0 || !Double.isFinite(range)) throw new IllegalArgumentException("Invalid flight range");
            this.rangeSquared = range * range;
            this.destination = destination;
            this.duration = Math.max(45, (int) Math.ceil(range * 6));
        }

        public FlightProgress tick() {
            LivingEntity player = SpiritEntity.this.owner;
            Vec3 target = this.destination.get();
            if (player == null || target == null || target.distanceToSqr(player.getEyePosition()) > this.rangeSquared
                    || ++this.ticks >= this.duration) return FlightProgress.FAILED;
            this.route.moveToward(target, 0.65);
            if (this.ticks >= 12 && SpiritEntity.this.position().distanceToSqr(target) <= ARRIVAL_RADIUS * ARRIVAL_RADIUS
                    && SpiritEntity.this.canFlyDirectly(target))
                return FlightProgress.ARRIVED;
            return FlightProgress.MOVING;
        }
    }

    private final class Flight implements TaskExecution {
        private final FlightLeg leg;
        private final Consumer<Boolean> completed;
        private FlightProgress progress = FlightProgress.MOVING;

        private Flight(double range, Supplier<@Nullable Vec3> destination, Consumer<Boolean> completed) {
            this.leg = SpiritEntity.this.flightLeg(range, destination);
            this.completed = completed;
        }

        @Override
        public boolean tick() {
            this.progress = this.leg.tick();
            return this.progress != FlightProgress.MOVING;
        }

        @Override
        public void stopped(End reason) {
            if (reason != End.CANCELLED)
                this.completed.accept(reason == End.COMPLETE && this.progress == FlightProgress.ARRIVED);
        }
    }
}
