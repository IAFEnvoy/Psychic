package com.iafenvoy.psychic.data.action;

import com.iafenvoy.psychic.Psychic;
import com.iafenvoy.psychic.api.SpiritAction;
import com.iafenvoy.psychic.api.SpiritContext;
import com.iafenvoy.psychic.api.SpiritReplies;
import com.iafenvoy.psychic.api.SpiritTarget;
import com.iafenvoy.psychic.api.TaskExecution;
import com.iafenvoy.psychic.api.TaskPolicy;
import com.iafenvoy.psychic.attachment.BlockSpiritData;
import com.iafenvoy.psychic.runtime.SpiritService;
import com.iafenvoy.psychic.runtime.task.SpiritTasks;
import com.iafenvoy.saturn.runtime.resulting.Result;
import com.mojang.serialization.MapCodec;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;

import java.util.Set;

public record NotifySmeltAction() implements SpiritAction {
    public static final MapCodec<NotifySmeltAction> CODEC = MapCodec.unit(new NotifySmeltAction());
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
        return target instanceof SpiritTarget.Fixed fixed && fixed.blockEntity() instanceof AbstractFurnaceBlockEntity;
    }

    @Override
    public Result<Component> execute(SpiritContext context) {
        var furnace = (AbstractFurnaceBlockEntity) ((SpiritTarget.Fixed) context.target()).blockEntity();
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
                    SpiritService.reply(context.player(), context.target(),
                            Component.translatable("psychic.growth.smelt_ready", runtime.cookedOutput().getHoverName()));
                    return true;
                }
                if (ItemStack.isSameItemSameComponents(furnace.getItem(0), input)) return false;
                SpiritService.reply(context.player(), context.target(), Component.translatable("psychic.furnace.changed"));
                return true;
            }
        };
        return SpiritTasks.submit(context, task) ? SpiritReplies.ok("psychic.growth.watch_furnace")
                : SpiritReplies.error("psychic.reply.busy");
    }
}
