package com.iafenvoy.psychic.data.spirit.builtin;

import com.iafenvoy.psychic.api.SpiritAction;
import com.iafenvoy.psychic.api.SpiritContext;
import com.iafenvoy.psychic.api.SpiritReplies;
import com.iafenvoy.psychic.api.SpiritTarget;
import com.iafenvoy.psychic.data.SpiritBehavior;
import com.iafenvoy.psychic.data.SpiritState;
import com.iafenvoy.psychic.entity.SpiritEntity;
import com.iafenvoy.psychic.runtime.SpiritProgression;
import com.iafenvoy.psychic.runtime.task.SpiritTasks;
import com.iafenvoy.psychic.runtime.task.TaskScheduler;
import com.iafenvoy.saturn.runtime.resulting.Result;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;

import java.util.Comparator;
import java.util.Locale;
import java.util.Optional;

public enum StatusAction implements SpiritAction {
    INSTANCE;
    public static final MapCodec<StatusAction> CODEC = MapCodec.unit(INSTANCE);

    @Override
    public MapCodec<StatusAction> codec() {
        return CODEC;
    }

    @Override
    public Result<Component> execute(SpiritContext context) {
        Result<Component> status = this.describe(context);
        SpiritProgression.View growth = SpiritProgression.view(context.level(), context.target());
        if (growth == null) return status;
        Optional<Holder.Reference<SpiritBehavior>> next = SpiritTasks.definitions(context.level(), context.target()).stream()
                .filter(entry -> entry.value().policy().minimumLevel() > growth.rank())
                .min(Comparator.comparingInt(entry -> entry.value().policy().minimumLevel()));
        return status.mapData(message -> {
            MutableComponent detail = message.copy().append(" · ").append(growth.status());
            next.ifPresent(entry -> {
                SpiritBehavior behavior = entry.value();
                Component name = behavior.wheel().map(wheel -> Component.translatable(wheel.title()))
                        .map(Component.class::cast)
                        .orElseGet(() -> Component.literal(behavior.commands().stream().findFirst().orElse(entry.key().identifier().toString())));
                detail.append(" · ").append(Component.translatable("psychic.growth.next_behavior", name, behavior.policy().minimumLevel()));
            });
            return detail;
        });
    }

    private Result<Component> describe(SpiritContext context) {
        SpiritState state = context.target().state();
        Optional<TaskScheduler.Snapshot> work = SpiritTasks.foreground(context);
        if (work.isPresent()) {
            TaskScheduler.Snapshot snapshot = work.get();
            Component stateText = Component.translatable("psychic.task.state." + snapshot.state().name().toLowerCase(Locale.ROOT));
            return snapshot.progress().map(progress -> SpiritReplies.ok("psychic.reply.task_progress", snapshot.id().toString(), stateText, progress)).orElseGet(() -> SpiritReplies.ok("psychic.reply.task_status", snapshot.id().toString(), stateText));
        }
        if (context.target() instanceof SpiritTarget.Fixed(BlockEntity blockEntity)
                && blockEntity instanceof FurnaceBlockEntity furnace)
            return SpiritReplies.ok("psychic.furnace.status", furnace.getItem(0).getCount(), furnace.getItem(1).getCount(), furnace.getItem(2).getCount(), Component.translatable(furnace.getBlockState().getValue(AbstractFurnaceBlock.LIT) ? "psychic.furnace.lit" : "psychic.furnace.unlit"));
        if (context.target() instanceof SpiritTarget.Fixed) return SpiritReplies.ok("psychic.reply.awake");
        if (context.entity().filter(SpiritEntity::isRestingFlight).isPresent())
            return SpiritReplies.ok("psychic.growth.waiting_for_mana");
        return SpiritReplies.ok("psychic.reply.pose." + state.pose().getSerializedName());
    }
}
