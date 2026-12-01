package com.iafenvoy.psychic.data.ability;

import com.iafenvoy.saturn.data.ability.AbilityType;
import com.mojang.serialization.MapCodec;

public record JukeboxAbility() implements AbilityType {
    public static final MapCodec<JukeboxAbility> CODEC = MapCodec.unit(new JukeboxAbility());

    @Override
    public MapCodec<JukeboxAbility> codec() {
        return CODEC;
    }
}
