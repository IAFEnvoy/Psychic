package com.iafenvoy.psychic.data.spirit.builtin;

import com.iafenvoy.psychic.api.SpiritContext;
import com.iafenvoy.psychic.data.spirit.FlightAction;
import com.iafenvoy.psychic.runtime.SpiritService;
import com.iafenvoy.saturn.runtime.resulting.Result;
import com.mojang.serialization.MapCodec;
import net.minecraft.network.chat.Component;

public enum CollectAction implements FlightAction {
    INSTANCE;
    public static final MapCodec<CollectAction> CODEC = MapCodec.unit(INSTANCE);

    @Override
    public MapCodec<CollectAction> codec() {
        return CODEC;
    }

    @Override
    public Result<Component> execute(SpiritContext context) {
        return SpiritService.collect(context);
    }
}
