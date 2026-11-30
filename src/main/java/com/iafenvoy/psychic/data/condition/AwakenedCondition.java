package com.iafenvoy.psychic.data.condition;

import com.iafenvoy.psychic.api.SpiritTarget;
import com.iafenvoy.saturn.data.condition.BlockCondition;
import com.iafenvoy.saturn.data.condition.ItemCondition;
import com.iafenvoy.saturn.data.context.condition.BlockConditionContext;
import com.iafenvoy.saturn.data.context.condition.ItemConditionContext;
import com.mojang.serialization.MapCodec;
import org.jspecify.annotations.NonNull;

public enum AwakenedCondition implements ItemCondition, BlockCondition {
    INSTANCE;
    public static final MapCodec<AwakenedCondition> CODEC = MapCodec.unit(INSTANCE);

    @Override
    public @NonNull MapCodec<AwakenedCondition> codec() {
        return CODEC;
    }

    @Override
    public boolean test(@NonNull ItemConditionContext context) {
        return SpiritConditionHelper.spirit(new SpiritTarget.Carried(context.stack())).isPresent();
    }

    @Override
    public boolean test(@NonNull BlockConditionContext context) {
        return SpiritConditionHelper.onBlock(context, target -> SpiritConditionHelper.spirit(target).isPresent());
    }
}
