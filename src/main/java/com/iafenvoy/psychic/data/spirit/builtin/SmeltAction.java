package com.iafenvoy.psychic.data.spirit.builtin;

import com.iafenvoy.psychic.api.SpiritContext;
import com.iafenvoy.psychic.api.SpiritReplies;
import com.iafenvoy.psychic.api.SpiritTarget;
import com.iafenvoy.psychic.data.spirit.FurnaceAction;
import com.iafenvoy.psychic.runtime.FurnaceWork;
import com.iafenvoy.psychic.runtime.MaterialSources;
import com.iafenvoy.psychic.runtime.MaterialWords;
import com.iafenvoy.saturn.runtime.resulting.Result;
import com.mojang.serialization.MapCodec;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;

import java.util.Optional;

public enum SmeltAction implements FurnaceAction {
    INSTANCE;
    public static final MapCodec<SmeltAction> CODEC = MapCodec.unit(INSTANCE);

    @Override
    public MapCodec<SmeltAction> codec() {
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
        if (!(context.target() instanceof SpiritTarget.Fixed(BlockEntity blockEntity))
                || !(blockEntity instanceof FurnaceBlockEntity furnace))
            return SpiritReplies.error("psychic.reply.unsupported");
        return FurnaceWork.start(context, furnace);
    }
}
