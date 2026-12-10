package com.iafenvoy.psychic.data.action;

import com.iafenvoy.psychic.api.SpiritContext;
import com.iafenvoy.psychic.api.SpiritTarget;
import com.iafenvoy.psychic.runtime.SpiritCompanions;
import com.iafenvoy.saturn.runtime.resulting.Result;
import com.mojang.serialization.MapCodec;
import net.minecraft.network.chat.Component;

public record EquipSpiritAction() implements CarriedAction {
    public static final MapCodec<EquipSpiritAction> CODEC = MapCodec.unit(new EquipSpiritAction());

    @Override
    public MapCodec<EquipSpiritAction> codec() {
        return CODEC;
    }

    @Override
    public Result<Component> execute(SpiritContext context) {
        return SpiritCompanions.equip(context.player(), (SpiritTarget.Carried) context.target());
    }
}
