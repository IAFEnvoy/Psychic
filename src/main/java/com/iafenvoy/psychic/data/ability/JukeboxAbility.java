package com.iafenvoy.psychic.data.ability;

import com.iafenvoy.saturn.data.ability.AbilityType;
import com.mojang.serialization.MapCodec;

public enum JukeboxAbility implements AbilityType {
    INSTANCE;
    public static final MapCodec<JukeboxAbility> CODEC = MapCodec.unit(INSTANCE);

    @Override
    public MapCodec<JukeboxAbility> codec() {
        return CODEC;
    }
}
