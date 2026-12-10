package com.iafenvoy.psychic.api;

import com.iafenvoy.psychic.data.SpiritGrowthProfile;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.resources.Identifier;
import net.minecraft.util.StringRepresentable;
import org.jspecify.annotations.NonNull;

import java.util.List;
import java.util.Locale;

public record TaskPolicy(Kind type, int priority, List<Target> targetTypes, List<Identifier> requires,
                         boolean interruptible, boolean resume, int timeoutTicks, int cooldownTicks,
                         double experiencePerResult, int minimumLevel) {
    public static final MapCodec<TaskPolicy> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            Kind.CODEC.fieldOf("type").forGetter(TaskPolicy::type),
            Codec.INT.optionalFieldOf("priority", 10).forGetter(TaskPolicy::priority),
            Target.CODEC.listOf().optionalFieldOf("target_types", List.of()).forGetter(TaskPolicy::targetTypes),
            Identifier.CODEC.listOf().optionalFieldOf("requires", List.of()).forGetter(TaskPolicy::requires),
            Codec.BOOL.optionalFieldOf("interruptible", true).forGetter(TaskPolicy::interruptible),
            Codec.BOOL.optionalFieldOf("resume", true).forGetter(TaskPolicy::resume),
            Codec.intRange(0, Integer.MAX_VALUE).optionalFieldOf("timeout_ticks", 0).forGetter(TaskPolicy::timeoutTicks),
            Codec.intRange(0, Integer.MAX_VALUE).optionalFieldOf("cooldown_ticks", 0).forGetter(TaskPolicy::cooldownTicks),
            Codec.doubleRange(0, 10_000).optionalFieldOf("experience_per_result", 0.0).codec().optionalFieldOf("growth", 0.0).forGetter(TaskPolicy::experiencePerResult),
            Codec.intRange(1, Integer.MAX_VALUE).optionalFieldOf("minimum_level", 1).forGetter(TaskPolicy::minimumLevel)
    ).apply(i, TaskPolicy::new));

    public int experienceUnits() {
        return (int) Math.round(this.experiencePerResult * SpiritGrowthProfile.XP_SCALE);
    }

    public enum Kind implements StringRepresentable {
        PASSIVE, ACTIVE, TRIGGERED, INSTANT;

        public static final Codec<Kind> CODEC = StringRepresentable.fromEnum(Kind::values);

        @Override
        public @NonNull String getSerializedName() {
            return this.name().toLowerCase(Locale.ROOT);
        }
    }

    public enum Target implements StringRepresentable {
        CARRIED, FIXED;

        public static final Codec<Target> CODEC = StringRepresentable.fromEnum(Target::values);

        public static Target of(SpiritTarget target) {
            return target instanceof SpiritTarget.Carried ? CARRIED : FIXED;
        }

        @Override
        public @NonNull String getSerializedName() {
            return this.name().toLowerCase(Locale.ROOT);
        }
    }
}
