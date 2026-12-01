package com.iafenvoy.psychic.data.action;

import com.iafenvoy.psychic.api.SpiritContext;
import com.iafenvoy.psychic.runtime.SpiritService;
import com.iafenvoy.saturn.runtime.resulting.Result;
import com.mojang.serialization.MapCodec;
import net.minecraft.network.chat.Component;

public record MineAction() implements FlightAction {
    public static final MapCodec<MineAction> CODEC = MapCodec.unit(new MineAction());

    @Override
    public MapCodec<MineAction> codec() {
        return CODEC;
    }

    @Override
    public Result<Component> execute(SpiritContext context) {
        return SpiritService.mine(context);
    }
}
