package com.iafenvoy.psychic.data.ability;

import com.iafenvoy.saturn.data.ability.AbilityType;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.Direction;

import java.util.Optional;

public record RedstoneSensorAbility(Optional<Direction> side) implements AbilityType {
    public static final MapCodec<RedstoneSensorAbility> CODEC =
            Direction.CODEC.optionalFieldOf("side").xmap(RedstoneSensorAbility::new, RedstoneSensorAbility::side);

    @Override
    public MapCodec<RedstoneSensorAbility> codec() {
        return CODEC;
    }
}
