package com.iafenvoy.psychic.api;

import com.iafenvoy.psychic.registry.PsychicRegistries;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;

public interface AttunementCondition {
    Codec<AttunementCondition> CODEC = Codec.lazyInitialized(() ->
            PsychicRegistries.CONDITION_TYPES.byNameCodec().dispatch(AttunementCondition::codec, codec -> codec));

    MapCodec<? extends AttunementCondition> codec();

    boolean test(SpiritContext context);
}
