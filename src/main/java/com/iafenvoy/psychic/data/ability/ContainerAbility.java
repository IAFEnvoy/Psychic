package com.iafenvoy.psychic.data.ability;

import com.iafenvoy.saturn.data.ability.AbilityType;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.Direction;

import java.util.Optional;

public record ContainerAbility(Optional<Direction> side) implements AbilityType {
    public static final MapCodec<ContainerAbility> CODEC =
            Direction.CODEC.optionalFieldOf("side").xmap(ContainerAbility::new, ContainerAbility::side);

    @Override
    public MapCodec<ContainerAbility> codec() {
        return CODEC;
    }
}
