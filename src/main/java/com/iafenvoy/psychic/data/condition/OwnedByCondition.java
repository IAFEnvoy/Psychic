package com.iafenvoy.psychic.data.condition;

import com.iafenvoy.psychic.api.SpiritTarget;
import com.iafenvoy.saturn.data.condition.BlockCondition;
import com.iafenvoy.saturn.data.condition.ItemCondition;
import com.iafenvoy.saturn.data.context.condition.BlockConditionContext;
import com.iafenvoy.saturn.data.context.condition.ItemConditionContext;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.Entity;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.util.Locale;

public record OwnedByCondition(Owner owner) implements ItemCondition, BlockCondition {
    public static final MapCodec<OwnedByCondition> CODEC = Owner.CODEC.optionalFieldOf("owner", Owner.ACTOR).xmap(OwnedByCondition::new, OwnedByCondition::owner);

    @Override
    public @NonNull MapCodec<OwnedByCondition> codec() {
        return CODEC;
    }

    private boolean matches(SpiritTarget target, @Nullable Entity actor) {
        return SpiritConditionHelper.spirit(target).filter(state -> switch (this.owner) {
            case ACTOR -> actor != null && state.ownedBy(actor.getUUID());
            case ANY -> state.owner().isPresent();
            case NONE -> state.owner().isEmpty();
        }).isPresent();
    }

    @Override
    public boolean test(@NonNull ItemConditionContext context) {
        return this.matches(new SpiritTarget.Carried(context.stack()), context.holder());
    }

    @Override
    public boolean test(@NonNull BlockConditionContext context) {
        return SpiritConditionHelper.onBlock(context, target -> this.matches(target, context.formula().caster()));
    }

    public enum Owner implements StringRepresentable {
        ACTOR, ANY, NONE;
        public static final Codec<Owner> CODEC = StringRepresentable.fromValues(Owner::values);

        @Override
        public @NonNull String getSerializedName() {
            return this.name().toLowerCase(Locale.ROOT);
        }
    }
}
