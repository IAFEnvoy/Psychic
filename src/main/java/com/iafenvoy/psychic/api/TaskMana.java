package com.iafenvoy.psychic.api;

import com.iafenvoy.psychic.data.SpiritGrowthProfile;
import com.iafenvoy.saturn.util.codec.MiscCodecs;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

public record TaskMana(double manaPerSecond, double minimumMana, double instantMana, double transferMana) {
    public static final TaskMana FREE = new TaskMana(0, 0, 0, 0);
    public static final Codec<TaskMana> CODEC = RecordCodecBuilder.create(i -> i.group(
            MiscCodecs.NON_NEGATIVE_DOUBLE.optionalFieldOf("mana_per_second", 0.0).forGetter(TaskMana::manaPerSecond),
            MiscCodecs.NON_NEGATIVE_DOUBLE.optionalFieldOf("minimum_mana", 0.0).forGetter(TaskMana::minimumMana),
            MiscCodecs.NON_NEGATIVE_DOUBLE.optionalFieldOf("instant_mana", 0.0).forGetter(TaskMana::instantMana),
            MiscCodecs.NON_NEGATIVE_DOUBLE.optionalFieldOf("transfer_mana", 0.0).forGetter(TaskMana::transferMana)
    ).apply(i, TaskMana::new));

    public int manaPerTick() {
        return (int) Math.round(this.manaPerSecond * SpiritGrowthProfile.MANA_SCALE / 20);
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
