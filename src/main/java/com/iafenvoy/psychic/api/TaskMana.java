package com.iafenvoy.psychic.api;

import com.iafenvoy.psychic.data.SpiritGrowthProfile;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

public record TaskMana(double manaPerSecond, double minimumMana, double instantMana, double transferMana) {
    public static final TaskMana FREE = new TaskMana(0, 0, 0, 0);
    private static final Codec<Double> AMOUNT = Codec.doubleRange(0, 10_000);
    public static final Codec<TaskMana> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            AMOUNT.optionalFieldOf("mana_per_second", 0.0).forGetter(TaskMana::manaPerSecond),
            AMOUNT.optionalFieldOf("minimum_mana", 0.0).forGetter(TaskMana::minimumMana),
            AMOUNT.optionalFieldOf("instant_mana", 0.0).forGetter(TaskMana::instantMana),
            AMOUNT.optionalFieldOf("transfer_mana", 0.0).forGetter(TaskMana::transferMana)
    ).apply(instance, TaskMana::new));

    public int manaPerTick() {
        return (int) Math.round(this.manaPerSecond * (SpiritGrowthProfile.MANA_SCALE / 20));
    }

    public int transferUnits() {
        return manaUnits(this.transferMana);
    }

    public int minimumUnits() {
        return manaUnits(this.minimumMana);
    }

    public int instantUnits() {
        return manaUnits(this.instantMana);
    }

    private static int manaUnits(double amount) {
        return (int) Math.round(amount * SpiritGrowthProfile.MANA_SCALE);
    }
}
