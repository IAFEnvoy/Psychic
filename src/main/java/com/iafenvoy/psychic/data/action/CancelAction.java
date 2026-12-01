package com.iafenvoy.psychic.data.action;

import com.iafenvoy.psychic.api.SpiritAction;
import com.iafenvoy.psychic.api.SpiritContext;
import com.iafenvoy.psychic.api.SpiritReplies;
import com.iafenvoy.psychic.api.SpiritTarget;
import com.iafenvoy.psychic.runtime.BulkSmelting;
import com.iafenvoy.psychic.runtime.FurnaceWork;
import com.iafenvoy.saturn.runtime.resulting.Result;
import com.mojang.serialization.MapCodec;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;

public record CancelAction() implements SpiritAction {
    public static final MapCodec<CancelAction> CODEC = MapCodec.unit(new CancelAction());

    @Override
    public MapCodec<CancelAction> codec() {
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
