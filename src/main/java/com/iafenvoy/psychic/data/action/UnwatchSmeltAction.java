package com.iafenvoy.psychic.data.action;

import com.iafenvoy.psychic.api.SpiritContext;
import com.iafenvoy.psychic.api.SpiritReplies;
import com.iafenvoy.psychic.api.SpiritTarget;
import com.iafenvoy.psychic.runtime.FurnaceAutomation;
import com.iafenvoy.saturn.runtime.resulting.Result;
import com.mojang.serialization.MapCodec;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;

public record UnwatchSmeltAction() implements FurnaceAutomationAction {
    public static final MapCodec<UnwatchSmeltAction> CODEC = MapCodec.unit(new UnwatchSmeltAction());

    @Override
    public MapCodec<UnwatchSmeltAction> codec() {
        return CODEC;
    }

    @Override
    public Result<Component> execute(SpiritContext context) {
        if (!(context.target() instanceof SpiritTarget.Fixed(BlockEntity blockEntity))
                || !(blockEntity instanceof FurnaceBlockEntity furnace))
            return SpiritReplies.error("psychic.reply.unsupported");
        return FurnaceAutomation.remove(furnace);
    }
}
