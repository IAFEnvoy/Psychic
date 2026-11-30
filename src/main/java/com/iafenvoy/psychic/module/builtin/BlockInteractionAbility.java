package com.iafenvoy.psychic.module.builtin;

import com.iafenvoy.saturn.data.ability.AbilityType;
import com.iafenvoy.saturn.data.action.BlockAction;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import java.util.Optional;

public record BlockInteractionAbility(int maxHoldTicks, int repeatIntervalTicks, Optional<BlockAction> onPress,
                                      Optional<BlockAction> onHold,
                                      Optional<BlockAction> onRelease) implements AbilityType {
    public static final int MAX_HOLD_TICKS = 600;
    public static final MapCodec<BlockInteractionAbility> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Codec.intRange(0, MAX_HOLD_TICKS).optionalFieldOf("max_hold_ticks", 0).forGetter(BlockInteractionAbility::maxHoldTicks),
            Codec.intRange(1, 200).optionalFieldOf("repeat_interval_ticks", 4).forGetter(BlockInteractionAbility::repeatIntervalTicks),
            BlockAction.CODEC.optionalFieldOf("on_press").forGetter(BlockInteractionAbility::onPress),
            BlockAction.CODEC.optionalFieldOf("on_hold").forGetter(BlockInteractionAbility::onHold),
            BlockAction.CODEC.optionalFieldOf("on_release").forGetter(BlockInteractionAbility::onRelease)
    ).apply(instance, BlockInteractionAbility::new));

    @Override
    public MapCodec<BlockInteractionAbility> codec() {
        return CODEC;
    }
}
