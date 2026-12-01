package com.iafenvoy.psychic.data.action;

import com.iafenvoy.psychic.api.SpiritContext;
import com.iafenvoy.psychic.runtime.SpiritService;
import com.iafenvoy.saturn.runtime.resulting.Result;
import com.mojang.serialization.MapCodec;
import net.minecraft.network.chat.Component;

public record CollectAction() implements FlightAction {
    public static final MapCodec<CollectAction> CODEC = MapCodec.unit(new CollectAction());

    @Override
    public MapCodec<CollectAction> codec() {
        return CODEC;
    }

    @Override
    public Result<Component> execute(SpiritContext context) {
        return SpiritService.collect(context);
    }
}
