package com.iafenvoy.psychic.data.action;

import com.iafenvoy.psychic.api.SpiritAction;
import com.iafenvoy.psychic.api.SpiritContext;
import com.iafenvoy.psychic.api.SpiritReplies;
import com.iafenvoy.psychic.api.SpiritTarget;
import com.iafenvoy.psychic.data.SpiritState;
import com.iafenvoy.psychic.entity.SpiritEntity;
import com.iafenvoy.psychic.runtime.SpiritProgression;
import com.iafenvoy.psychic.runtime.task.SpiritTasks;
import com.iafenvoy.psychic.runtime.task.TaskScheduler;
import com.iafenvoy.saturn.runtime.resulting.Result;
import com.mojang.serialization.MapCodec;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;

import java.util.Locale;
import java.util.Optional;

public record StatusAction() implements SpiritAction {
    public static final MapCodec<StatusAction> CODEC = MapCodec.unit(new StatusAction());

    @Override
    public MapCodec<StatusAction> codec() {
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
