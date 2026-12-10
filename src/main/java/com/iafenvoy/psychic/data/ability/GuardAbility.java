package com.iafenvoy.psychic.data.ability;

import com.iafenvoy.psychic.data.SpiritGrowthProfile;
import com.iafenvoy.saturn.data.ability.AbilityType;
import com.iafenvoy.saturn.data.condition.DamageCondition;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import java.util.Optional;

public record GuardAbility(int minimumLevel, double mana, int durability, Optional<Integer> survivingDurability,
                           int cooldownTicks, int priority, boolean allowPvp, boolean allowBreak,
                           DamageCondition damageCondition) implements AbilityType {
    public static final MapCodec<GuardAbility> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            Codec.intRange(1, 100).optionalFieldOf("minimum_level", 5).forGetter(GuardAbility::minimumLevel),
            Codec.doubleRange(0, 100000).optionalFieldOf("mana", 40.0).forGetter(GuardAbility::mana),
            Codec.intRange(0, 1000000).optionalFieldOf("durability", 8).forGetter(GuardAbility::durability),
            Codec.intRange(1, Integer.MAX_VALUE).optionalFieldOf("surviving_durability").forGetter(GuardAbility::survivingDurability),
            Codec.intRange(1, 72000).optionalFieldOf("cooldown_ticks", 1200).forGetter(GuardAbility::cooldownTicks),
            Codec.INT.optionalFieldOf("priority", 0).forGetter(GuardAbility::priority),
            Codec.BOOL.optionalFieldOf("allow_pvp", false).forGetter(GuardAbility::allowPvp),
            Codec.BOOL.optionalFieldOf("allow_break", false).forGetter(GuardAbility::allowBreak),
            DamageCondition.optionalCodec("damage_condition").forGetter(GuardAbility::damageCondition)
    ).apply(i, GuardAbility::new));

    public int manaUnits() {
        return (int) Math.round(this.mana * SpiritGrowthProfile.MANA_SCALE);
    }

    @Override
    public MapCodec<GuardAbility> codec() {
        return CODEC;
    }
}
