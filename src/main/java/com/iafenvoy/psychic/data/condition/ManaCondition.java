package com.iafenvoy.psychic.data.condition;

import com.iafenvoy.psychic.api.SpiritTarget;
import com.iafenvoy.psychic.data.SpiritGrowthProfile;
import com.iafenvoy.saturn.data.condition.BlockCondition;
import com.iafenvoy.saturn.data.condition.ItemCondition;
import com.iafenvoy.saturn.data.context.condition.BlockConditionContext;
import com.iafenvoy.saturn.data.context.condition.ItemConditionContext;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import org.jspecify.annotations.NonNull;

public record ManaCondition(double minimum) implements ItemCondition, BlockCondition {
    public static final MapCodec<ManaCondition> CODEC = Codec.doubleRange(0, 100_000)
            .fieldOf("minimum").xmap(ManaCondition::new, ManaCondition::minimum);

    @Override
    public @NonNull MapCodec<ManaCondition> codec() {
        return CODEC;
    }

    private boolean matches(SpiritTarget target) {
        return SpiritConditionHelper.spirit(target).isPresent() && target.growth()
                .filter(growth -> growth.mana() / (double) SpiritGrowthProfile.MANA_SCALE >= this.minimum).isPresent();
    }

    @Override
    public boolean test(@NonNull ItemConditionContext context) {
        return this.matches(new SpiritTarget.Carried(context.stack()));
    }

    @Override
    public boolean test(@NonNull BlockConditionContext context) {
        return SpiritConditionHelper.onBlock(context, this::matches);
    }
}
