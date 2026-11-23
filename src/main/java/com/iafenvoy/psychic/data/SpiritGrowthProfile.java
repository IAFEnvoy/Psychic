package com.iafenvoy.psychic.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

public record SpiritGrowthProfile(int maxLevel, int baseMana, int manaPerLevel, double recovery,
                                  double recoveryPerLevel, int chatCost, int baseExperience, int experienceStep) {
    public static final int MANA_SCALE = 20_000;
    public static final int XP_SCALE = 1_000;
    static final int MAX_MANA = 100_000;
    public static final SpiritGrowthProfile DEFAULT = new SpiritGrowthProfile(10, 100, 10, 0.5, 0.05, 20, 80, 40);
    public static final Codec<SpiritGrowthProfile> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.intRange(1, 100).optionalFieldOf("max_level", DEFAULT.maxLevel).forGetter(SpiritGrowthProfile::maxLevel),
            Codec.intRange(1, 1000).optionalFieldOf("base_mana", DEFAULT.baseMana).forGetter(SpiritGrowthProfile::baseMana),
            Codec.intRange(0, 1000).optionalFieldOf("mana_per_level", DEFAULT.manaPerLevel).forGetter(SpiritGrowthProfile::manaPerLevel),
            Codec.doubleRange(0, 1000).optionalFieldOf("recovery_per_second", DEFAULT.recovery).forGetter(SpiritGrowthProfile::recovery),
            Codec.doubleRange(0, 1000).optionalFieldOf("recovery_per_level", DEFAULT.recoveryPerLevel).forGetter(SpiritGrowthProfile::recoveryPerLevel),
            Codec.intRange(0, MAX_MANA).optionalFieldOf("chat_cost", DEFAULT.chatCost).forGetter(SpiritGrowthProfile::chatCost),
            Codec.intRange(1, 1_000_000).optionalFieldOf("base_experience", DEFAULT.baseExperience).forGetter(SpiritGrowthProfile::baseExperience),
            Codec.intRange(0, 1_000_000).optionalFieldOf("experience_step", DEFAULT.experienceStep).forGetter(SpiritGrowthProfile::experienceStep)
    ).apply(instance, SpiritGrowthProfile::new));

    public int level(long experience) {
        int level = 1;
        while (level < this.maxLevel && experience >= this.experienceAt(level + 1)) level++;
        return level;
    }

    public long experienceAt(int level) {
        long steps = level - 1L;
        return (steps * this.baseExperience + steps * (steps - 1) / 2 * this.experienceStep) * XP_SCALE;
    }

    public int manaLimit(int level) {
        return (this.baseMana + (level - 1) * this.manaPerLevel) * MANA_SCALE;
    }

    public int recoveryPerTick(int level) {
        return (int) Math.round((this.recovery + (level - 1) * this.recoveryPerLevel) * (MANA_SCALE / 20));
    }
}
