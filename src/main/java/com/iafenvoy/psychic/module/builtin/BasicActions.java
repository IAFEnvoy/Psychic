package com.iafenvoy.psychic.module.builtin;

import com.iafenvoy.psychic.api.*;
import com.iafenvoy.psychic.data.SpiritState;
import com.iafenvoy.psychic.entity.SpiritEntity;
import com.iafenvoy.psychic.spirit.*;
import com.iafenvoy.psychic.task.SpiritTasks;
import com.iafenvoy.psychic.task.TaskScheduler;
import com.iafenvoy.saturn.data.ability.Ability;
import com.iafenvoy.saturn.runtime.resulting.Result;
import com.iafenvoy.saturn.util.codec.MiscCodecs;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;

import java.util.Locale;
import java.util.Optional;
import java.util.Set;

public final class BasicActions {
    private BasicActions() {
    }

    private interface CarriedAction extends SpiritAction {
        @Override
        default Set<TaskPolicy.Target> targets() {
            return Set.of(TaskPolicy.Target.CARRIED);
        }
    }

    private interface FlightAction extends CarriedAction {
        @Override
        default Set<TaskPolicy.Kind> kinds() {
            return Set.of(TaskPolicy.Kind.ACTIVE, TaskPolicy.Kind.TRIGGERED);
        }
    }

    public record SetPose(SpiritState.Pose pose) implements CarriedAction {
        public static final MapCodec<SetPose> CODEC = SpiritState.Pose.CODEC.fieldOf("pose").xmap(SetPose::new, SetPose::pose);

        @Override
        public MapCodec<SetPose> codec() {
            return CODEC;
        }

        @Override
        public Result<Component> execute(SpiritContext context) {
            if (!(context.target() instanceof SpiritTarget.Carried carried))
                return SpiritReplies.error("psychic.reply.unsupported");
            return SpiritCompanions.setPose(context.player(), carried, this.pose);
        }
    }

    public record Status() implements SpiritAction {
        public static final MapCodec<Status> CODEC = MapCodec.unit(new Status());

        @Override
        public MapCodec<Status> codec() {
            return CODEC;
        }

        @Override
        public Result<Component> execute(SpiritContext context) {
            Result<Component> status = this.describe(context);
            SpiritProgression.View growth = SpiritProgression.view(context.level(), context.target());
            return growth == null ? status : status.mapData(message -> message.copy().append(" · ").append(growth.status()));
        }

        private Result<Component> describe(SpiritContext context) {
            SpiritState state = context.target().state();
            Optional<TaskScheduler.Snapshot> work = SpiritTasks.foreground(context);
            if (work.isPresent()) {
                TaskScheduler.Snapshot snapshot = work.get();
                Component stateText = Component.translatable("psychic.task.state." + snapshot.state().name().toLowerCase(Locale.ROOT));
                return snapshot.progress().map(progress -> SpiritReplies.ok("psychic.reply.task_progress", snapshot.id().toString(), stateText, progress))
                        .orElseGet(() -> SpiritReplies.ok("psychic.reply.task_status", snapshot.id().toString(), stateText));
            }
            if (context.target() instanceof SpiritTarget.Fixed(
                    BlockEntity blockEntity
            ) && blockEntity instanceof FurnaceBlockEntity furnace) {
                return SpiritReplies.ok("psychic.furnace.status", furnace.getItem(0).getCount(), furnace.getItem(1).getCount(),
                        furnace.getItem(2).getCount(), Component.translatable(furnace.getBlockState().getValue(AbstractFurnaceBlock.LIT)
                                ? "psychic.furnace.lit" : "psychic.furnace.unlit"));
            }
            if (context.target() instanceof SpiritTarget.Fixed) return SpiritReplies.ok("psychic.reply.awake");
            if (context.entity().filter(SpiritEntity::isRestingFlight).isPresent())
                return SpiritReplies.ok("psychic.growth.waiting_for_mana");
            return SpiritReplies.ok("psychic.reply.pose." + state.pose().getSerializedName());
        }
    }

    public record Say(Component text) implements SpiritAction {
        public static final MapCodec<Say> CODEC = MiscCodecs.TRANSLATABLE_COMPONENT.fieldOf("text").xmap(Say::new, Say::text);

        @Override
        public MapCodec<Say> codec() {
            return CODEC;
        }

        @Override
        public Result<Component> execute(SpiritContext context) {
            return Result.success(this.text);
        }
    }

    public record Assist(Holder<Ability> ability) implements FlightAction {
        public static final MapCodec<Assist> CODEC = Ability.CODEC.fieldOf("ability").xmap(Assist::new, Assist::ability);

        @Override
        public MapCodec<Assist> codec() {
            return CODEC;
        }

        @Override
        public boolean supportsActor(LivingEntity actor) {
            return true;
        }

        @Override
        public Result<Component> execute(SpiritContext context) {
            return SpiritService.assist(context, this.ability);
        }
    }

    public record Collect() implements FlightAction {
        public static final MapCodec<Collect> CODEC = MapCodec.unit(new Collect());

        @Override
        public MapCodec<Collect> codec() {
            return CODEC;
        }

        @Override
        public Result<Component> execute(SpiritContext context) {
            return SpiritService.collect(context);
        }
    }

    public record Mine() implements FlightAction {
        public static final MapCodec<Mine> CODEC = MapCodec.unit(new Mine());

        @Override
        public MapCodec<Mine> codec() {
            return CODEC;
        }

        @Override
        public Result<Component> execute(SpiritContext context) {
            return SpiritService.mine(context);
        }
    }

    private interface FurnaceAction extends SpiritAction {
        @Override
        default boolean compactCommand() {
            return true;
        }

        @Override
        default Set<TaskPolicy.Target> targets() {
            return Set.of(TaskPolicy.Target.FIXED);
        }

        @Override
        default Set<TaskPolicy.Kind> kinds() {
            return Set.of(TaskPolicy.Kind.ACTIVE, TaskPolicy.Kind.TRIGGERED);
        }

        @Override
        default boolean supports(SpiritTarget target) {
            return target instanceof SpiritTarget.Fixed(
                    BlockEntity blockEntity
            ) && blockEntity instanceof FurnaceBlockEntity;
        }
    }

    public record Smelt() implements FurnaceAction {
        public static final MapCodec<Smelt> CODEC = MapCodec.unit(new Smelt());

        @Override
        public MapCodec<Smelt> codec() {
            return CODEC;
        }

        @Override
        public boolean parsesArguments(String arguments) {
            return MaterialSources.parse(arguments) != null;
        }

        @Override
        public Optional<String> resolveArguments(MaterialWords words, String arguments) {
            return Optional.ofNullable(words.request(arguments)).map(MaterialSources.Request::arguments);
        }

        @Override
        public Result<Component> execute(SpiritContext context) {
            if (!(context.target() instanceof SpiritTarget.Fixed(
                    BlockEntity blockEntity
            )) || !(blockEntity instanceof FurnaceBlockEntity furnace))
                return SpiritReplies.error("psychic.reply.unsupported");
            return FurnaceWork.start(context, furnace);
        }
    }

    public record SmeltAll() implements FurnaceAction {
        public static final MapCodec<SmeltAll> CODEC = MapCodec.unit(new SmeltAll());

        @Override
        public MapCodec<SmeltAll> codec() {
            return CODEC;
        }

        @Override
        public boolean parsesArguments(String arguments) {
            return BulkSmelting.parseItem(arguments) != null;
        }

        @Override
        public Optional<String> resolveArguments(MaterialWords words, String arguments) {
            return Optional.ofNullable(words.item(arguments)).map(BuiltInRegistries.ITEM::getKey).map(Object::toString);
        }

        @Override
        public Result<Component> execute(SpiritContext context) {
            if (!(context.target() instanceof SpiritTarget.Fixed(
                    BlockEntity blockEntity
            )) || !(blockEntity instanceof FurnaceBlockEntity furnace))
                return SpiritReplies.error("psychic.reply.unsupported");
            return BulkSmelting.start(context, furnace);
        }
    }

    public enum FurnaceTriggerAction implements FurnaceAction {
        INSTALL, REMOVE, RUN;

        public static final MapCodec<FurnaceTriggerAction> INSTALL_CODEC = MapCodec.unit(INSTALL);
        public static final MapCodec<FurnaceTriggerAction> REMOVE_CODEC = MapCodec.unit(REMOVE);
        public static final MapCodec<FurnaceTriggerAction> RUN_CODEC = MapCodec.unit(RUN);

        @Override
        public MapCodec<FurnaceTriggerAction> codec() {
            return switch (this) {
                case INSTALL -> INSTALL_CODEC;
                case REMOVE -> REMOVE_CODEC;
                case RUN -> RUN_CODEC;
            };
        }

        @Override
        public Set<TaskPolicy.Kind> kinds() {
            return Set.of(this == RUN ? TaskPolicy.Kind.TRIGGERED : TaskPolicy.Kind.INSTANT);
        }

        @Override
        public boolean parsesArguments(String arguments) {
            return FurnaceAutomation.parsesArguments(arguments);
        }

        @Override
        public Optional<String> resolveArguments(MaterialWords words, String arguments) {
            return FurnaceAutomation.resolveArguments(words, arguments);
        }

        @Override
        public boolean compactCommand() {
            return false;
        }

        @Override
        public Result<Component> execute(SpiritContext context) {
            if (!(context.target() instanceof SpiritTarget.Fixed(
                    BlockEntity blockEntity
            )) || !(blockEntity instanceof FurnaceBlockEntity furnace))
                return SpiritReplies.error("psychic.reply.unsupported");
            return switch (this) {
                case INSTALL -> FurnaceAutomation.install(context, furnace);
                case REMOVE -> FurnaceAutomation.remove(furnace);
                case RUN -> FurnaceAutomation.run(context, furnace);
            };
        }
    }

    public record Cancel() implements SpiritAction {
        public static final MapCodec<Cancel> CODEC = MapCodec.unit(new Cancel());

        @Override
        public MapCodec<Cancel> codec() {
            return CODEC;
        }

        @Override
        public Result<Component> execute(SpiritContext context) {
            if (context.target() instanceof SpiritTarget.Fixed(BlockEntity entity) && BulkSmelting.cancel(entity))
                return SpiritReplies.ok("psychic.furnace.bulk_cancelled");
            if (context.target() instanceof SpiritTarget.Fixed(
                    BlockEntity blockEntity
            )
                    && blockEntity instanceof FurnaceBlockEntity furnace && FurnaceWork.cancelLoad(furnace))
                return SpiritReplies.ok("psychic.furnace.load_cancelled");
            if (FurnaceWork.order(context.target()).isEmpty()) return SpiritReplies.error("psychic.reply.no_order");
            FurnaceWork.clearOrder(context.target());
            return SpiritReplies.ok("psychic.furnace.cancelled");
        }
    }

    public record Fetch() implements FlightAction {
        public static final MapCodec<Fetch> CODEC = MapCodec.unit(new Fetch());

        @Override
        public MapCodec<Fetch> codec() {
            return CODEC;
        }

        @Override
        public boolean parsesArguments(String arguments) {
            return MaterialWords.defaults().fetchRequest(arguments) != null;
        }

        @Override
        public Optional<String> resolveArguments(MaterialWords words, String arguments) {
            return Optional.ofNullable(words.fetchRequest(arguments)).map(MaterialSources.FetchRequest::arguments);
        }

        @Override
        public boolean compactCommand() {
            return true;
        }

        @Override
        public Result<Component> execute(SpiritContext context) {
            return MaterialFetch.start(context);
        }
    }

    public record Follow() implements CarriedAction {
        public static final MapCodec<Follow> CODEC = MapCodec.unit(new Follow());

        @Override
        public MapCodec<Follow> codec() {
            return CODEC;
        }

        @Override
        public Set<TaskPolicy.Kind> kinds() {
            return Set.of(TaskPolicy.Kind.PASSIVE);
        }

        @Override
        public Goal createGoal(SpiritEntity entity) {
            return entity.followGoal();
        }

        @Override
        public Result<Component> execute(SpiritContext context) {
            return SpiritReplies.error("psychic.reply.unsupported");
        }
    }

    public record Wander() implements CarriedAction {
        public static final MapCodec<Wander> CODEC = MapCodec.unit(new Wander());

        @Override
        public MapCodec<Wander> codec() {
            return CODEC;
        }

        @Override
        public Set<TaskPolicy.Kind> kinds() {
            return Set.of(TaskPolicy.Kind.PASSIVE);
        }

        @Override
        public Goal createGoal(SpiritEntity entity) {
            return entity.wanderGoal();
        }

        @Override
        public Result<Component> execute(SpiritContext context) {
            return SpiritReplies.error("psychic.reply.unsupported");
        }
    }
}
