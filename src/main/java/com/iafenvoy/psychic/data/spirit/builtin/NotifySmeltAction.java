package com.iafenvoy.psychic.data.spirit.builtin;

import com.iafenvoy.psychic.Psychic;
import com.iafenvoy.psychic.api.*;
import com.iafenvoy.psychic.attachment.BlockSpiritData;
import com.iafenvoy.psychic.runtime.SpiritService;
import com.iafenvoy.psychic.runtime.task.SpiritTasks;
import com.iafenvoy.saturn.runtime.resulting.Result;
import com.mojang.serialization.MapCodec;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.Set;

public enum NotifySmeltAction implements SpiritAction {
    INSTANCE;
    public static final MapCodec<NotifySmeltAction> CODEC = MapCodec.unit(INSTANCE);
    private static final Identifier CHANNEL = Psychic.id("observe_smelt");

    @Override
    public MapCodec<NotifySmeltAction> codec() {
        return CODEC;
    }

    @Override
    public Set<TaskPolicy.Target> targets() {
        return Set.of(TaskPolicy.Target.FIXED);
    }

    @Override
    public Set<TaskPolicy.Kind> kinds() {
        return Set.of(TaskPolicy.Kind.ACTIVE);
    }

    @Override
    public boolean supports(SpiritTarget target) {
        return target instanceof SpiritTarget.Fixed(
                BlockEntity blockEntity
        ) && blockEntity instanceof AbstractFurnaceBlockEntity;
    }

    @Override
    public Result<Component> execute(SpiritContext context) {
        AbstractFurnaceBlockEntity furnace = (AbstractFurnaceBlockEntity) ((SpiritTarget.Fixed) context.target()).blockEntity();
        ItemStack input = furnace.getItem(0).copyWithCount(1);
        if (input.isEmpty()) return SpiritReplies.error("psychic.growth.no_furnace_input");
        BlockSpiritData runtime = BlockSpiritData.of(furnace);
        long before = runtime.cookCount();
        TaskExecution task = new TaskExecution() {
            @Override
            public Identifier channel() {
                return CHANNEL;
            }

            @Override
            public boolean tick() {
                if (runtime.cookCount() != before && ItemStack.isSameItemSameComponents(runtime.cookedInput(), input)) {
                    SpiritService.reply(context.player(), context.target(), Component.translatable("psychic.growth.smelt_ready", runtime.cookedOutput().getHoverName()));
                    return true;
                }
                if (ItemStack.isSameItemSameComponents(furnace.getItem(0), input)) return false;
                SpiritService.reply(context.player(), context.target(), Component.translatable("psychic.furnace.changed"));
                return true;
            }
        };
        return SpiritTasks.submit(context, task) ? SpiritReplies.ok("psychic.growth.watch_furnace") : SpiritReplies.error("psychic.reply.busy");
    }
}
