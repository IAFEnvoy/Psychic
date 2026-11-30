package com.iafenvoy.psychic.module.builtin;

import com.iafenvoy.saturn.data.ability.AbilityType;
import com.iafenvoy.saturn.data.action.BiEntityAction;
import com.iafenvoy.saturn.data.condition.BiEntityCondition;
import com.iafenvoy.saturn.util.formula.NumberProvider;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

public record StrikeAbility(NumberProvider damage, int intervalTicks, int pursuitRange,
                            BiEntityCondition targetCondition, BiEntityAction onHit) implements AbilityType {
    public static final int DEFAULT_PURSUIT_RANGE = 32;
    public static final MapCodec<StrikeAbility> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            NumberProvider.CODEC.fieldOf("damage").forGetter(StrikeAbility::damage),
            Codec.intRange(10, 200).optionalFieldOf("attack_interval_ticks", 20).forGetter(StrikeAbility::intervalTicks),
            Codec.intRange(6, 32).optionalFieldOf("pursuit_range", DEFAULT_PURSUIT_RANGE).forGetter(StrikeAbility::pursuitRange),
            BiEntityCondition.optionalCodec("target_condition").forGetter(StrikeAbility::targetCondition),
            BiEntityAction.optionalCodec("on_hit").forGetter(StrikeAbility::onHit)
    ).apply(instance, StrikeAbility::new));

    @Override
    public MapCodec<StrikeAbility> codec() {
        return CODEC;
    }
}
