package com.iafenvoy.psychic.data.spirit.builtin;

import com.iafenvoy.psychic.api.SpiritContext;
import com.iafenvoy.psychic.api.SpiritTarget;
import com.iafenvoy.psychic.data.spirit.CarriedAction;
import com.iafenvoy.psychic.runtime.SpiritCompanions;
import com.iafenvoy.saturn.runtime.resulting.Result;
import com.mojang.serialization.MapCodec;
import net.minecraft.network.chat.Component;

public enum EquipSpiritAction implements CarriedAction {
    INSTANCE;
    public static final MapCodec<EquipSpiritAction> CODEC = MapCodec.unit(INSTANCE);

    @Override
    public MapCodec<EquipSpiritAction> codec() {
        return CODEC;
    }

    @Override
    public Result<Component> execute(SpiritContext context) {
        return SpiritCompanions.equip(context.player(), (SpiritTarget.Carried) context.target());
    }
}
