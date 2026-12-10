package com.iafenvoy.psychic.data.spirit.builtin;

import com.iafenvoy.psychic.api.SpiritContext;
import com.iafenvoy.psychic.api.SpiritReplies;
import com.iafenvoy.psychic.api.SpiritTarget;
import com.iafenvoy.psychic.api.TaskPolicy;
import com.iafenvoy.psychic.data.spirit.FurnaceAutomationAction;
import com.iafenvoy.psychic.runtime.FurnaceAutomation;
import com.iafenvoy.saturn.runtime.resulting.Result;
import com.mojang.serialization.MapCodec;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;

import java.util.Set;

public enum SmeltWhenAvailableAction implements FurnaceAutomationAction {
    INSTANCE;
    public static final MapCodec<SmeltWhenAvailableAction> CODEC = MapCodec.unit(INSTANCE);

    @Override
    public MapCodec<SmeltWhenAvailableAction> codec() {
        return CODEC;
    }

    @Override
    public Set<TaskPolicy.Kind> kinds() {
        return Set.of(TaskPolicy.Kind.TRIGGERED);
    }

    @Override
    public Result<Component> execute(SpiritContext context) {
        if (!(context.target() instanceof SpiritTarget.Fixed(BlockEntity blockEntity))
                || !(blockEntity instanceof FurnaceBlockEntity furnace))
            return SpiritReplies.error("psychic.reply.unsupported");
        return FurnaceAutomation.run(context, furnace);
    }
}
