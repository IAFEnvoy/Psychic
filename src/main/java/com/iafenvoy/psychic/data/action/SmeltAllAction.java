package com.iafenvoy.psychic.data.action;

import com.iafenvoy.psychic.api.SpiritContext;
import com.iafenvoy.psychic.api.SpiritReplies;
import com.iafenvoy.psychic.api.SpiritTarget;
import com.iafenvoy.psychic.runtime.BulkSmelting;
import com.iafenvoy.psychic.runtime.MaterialWords;
import com.iafenvoy.saturn.runtime.resulting.Result;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;

import java.util.Optional;

public record SmeltAllAction() implements FurnaceAction {
    public static final MapCodec<SmeltAllAction> CODEC = MapCodec.unit(new SmeltAllAction());

    @Override
    public MapCodec<SmeltAllAction> codec() {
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
