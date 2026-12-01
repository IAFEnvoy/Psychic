package com.iafenvoy.psychic.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;

public record SpiritGrowth(int mana, long experience) {
    public static final Codec<SpiritGrowth> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.intRange(0, SpiritGrowthProfile.MAX_MANA * SpiritGrowthProfile.MANA_SCALE).fieldOf("mana").forGetter(SpiritGrowth::mana),
            Codec.LONG.validate(value -> value >= 0 ? DataResult.success(value) : DataResult.error(() -> "Negative spirit experience")).optionalFieldOf("experience", 0L).forGetter(SpiritGrowth::experience)
    ).apply(i, SpiritGrowth::new));
}
