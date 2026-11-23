package com.iafenvoy.psychic.module.builtin;

import com.iafenvoy.saturn.data.ability.AbilityType;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;

public record StorageAbility(int slots) implements AbilityType {
    public static final int MAX_SLOTS = 27;
    public static final MapCodec<StorageAbility> CODEC = Codec.intRange(1, MAX_SLOTS).fieldOf("slots")
            .xmap(StorageAbility::new, StorageAbility::slots);

    @Override
    public MapCodec<StorageAbility> codec() {
        return CODEC;
    }
}
