package com.iafenvoy.psychic.module.builtin;

import com.iafenvoy.psychic.api.AttunementCondition;
import com.iafenvoy.psychic.api.SpiritContext;
import com.iafenvoy.psychic.data.SpiritState;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;

public final class BasicConditions {
    private BasicConditions() {
    }

    public record Always() implements AttunementCondition {
        public static final MapCodec<Always> CODEC = MapCodec.unit(new Always());

        @Override
        public MapCodec<Always> codec() {
            return CODEC;
        }

        @Override
        public boolean test(SpiritContext context) {
            return true;
        }
    }

    public record Progress(int minimum) implements AttunementCondition {
        public static final MapCodec<Progress> CODEC = Codec.intRange(1, Integer.MAX_VALUE)
                .fieldOf("minimum").xmap(Progress::new, Progress::minimum);

        @Override
        public MapCodec<Progress> codec() {
            return CODEC;
        }

        @Override
        public boolean test(SpiritContext context) {
            return context.target().state().map(SpiritState::progress).orElse(0) >= this.minimum;
        }
    }
}
