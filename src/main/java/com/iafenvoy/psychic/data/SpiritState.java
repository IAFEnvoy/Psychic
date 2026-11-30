package com.iafenvoy.psychic.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.util.StringRepresentable;
import org.jspecify.annotations.NonNull;

import java.util.Locale;
import java.util.Optional;

public record SpiritState(Pose pose, boolean autoAssist, Optional<SpiritGrowth> growth) {
    public static final SpiritState DEFAULT = new SpiritState(Pose.BACK, true, Optional.empty());
    public static final MapCodec<SpiritState> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Pose.CODEC.optionalFieldOf("pose", Pose.BACK).forGetter(SpiritState::pose),
            Codec.BOOL.optionalFieldOf("auto_assist", true).forGetter(SpiritState::autoAssist),
            SpiritGrowth.CODEC.optionalFieldOf("growth").forGetter(SpiritState::growth)
    ).apply(instance, SpiritState::new));

    public SpiritState posed(Pose value) {
        return new SpiritState(value, this.autoAssist, this.growth);
    }

    public SpiritState assisting(boolean value) {
        return new SpiritState(this.pose, value, this.growth);
    }

    public SpiritState withGrowth(SpiritGrowth value) {
        return new SpiritState(this.pose, this.autoAssist, Optional.of(value));
    }

    public enum Pose implements StringRepresentable {
        BACK, HOVER, FREE;

        public static final Codec<Pose> CODEC = StringRepresentable.fromEnum(Pose::values);

        @Override
        public @NonNull String getSerializedName() {
            return this.name().toLowerCase(Locale.ROOT);
        }
    }
}
