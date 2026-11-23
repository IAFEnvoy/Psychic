package com.iafenvoy.psychic.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

public record SpiritGrowth(int mana, long experience) {
    public static final MapCodec<SpiritGrowth> MAP_CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Codec.intRange(0, SpiritGrowthProfile.MAX_MANA * SpiritGrowthProfile.MANA_SCALE)
                    .fieldOf("mana").forGetter(SpiritGrowth::mana),
            Codec.LONG.validate(value -> value >= 0 ? DataResult.success(value) : DataResult.error(() -> "Negative spirit experience"))
                    .optionalFieldOf("experience", 0L).forGetter(SpiritGrowth::experience)
    ).apply(instance, SpiritGrowth::new));
    public static final Codec<SpiritGrowth> CODEC = MAP_CODEC.codec();
}
