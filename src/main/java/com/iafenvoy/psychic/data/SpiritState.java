package com.iafenvoy.psychic.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.UUIDUtil;
import net.minecraft.resources.Identifier;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.EntityReference;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.NonNull;

import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

public record SpiritState(UUID id, Optional<EntityReference<LivingEntity>> owner, Optional<Identifier> definition, int progress,
                          Pose pose, Optional<FurnaceOrder> order, boolean autoAssist) {
    public static final MapCodec<SpiritState> MAP_CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            UUIDUtil.CODEC.fieldOf("id").forGetter(SpiritState::id),
            EntityReference.<LivingEntity>codec().optionalFieldOf("owner").forGetter(SpiritState::owner),
            Identifier.CODEC.optionalFieldOf("definition").forGetter(SpiritState::definition),
            Codec.intRange(0, Integer.MAX_VALUE).optionalFieldOf("progress", 0).forGetter(SpiritState::progress),
            Pose.CODEC.optionalFieldOf("pose", Pose.BACK).forGetter(SpiritState::pose),
            FurnaceOrder.CODEC.optionalFieldOf("order").forGetter(SpiritState::order),
            Codec.BOOL.optionalFieldOf("auto_assist", true).forGetter(SpiritState::autoAssist)
    ).apply(instance, SpiritState::new));
    public static final Codec<SpiritState> CODEC = MAP_CODEC.codec();

    public static SpiritState dormant() {
        return new SpiritState(UUID.randomUUID(), Optional.empty(), Optional.empty(), 0, Pose.BACK, Optional.empty(), true);
    }

    public boolean awakened() {
        return this.definition.isPresent();
    }

    public boolean ownedBy(LivingEntity entity) {
        return this.ownedBy(entity.getUUID());
    }

    public boolean ownedBy(UUID entityId) {
        return this.owner.filter(reference -> reference.getUUID().equals(entityId)).isPresent();
    }

    public SpiritState withOwner(Optional<EntityReference<LivingEntity>> value) {
        return new SpiritState(this.id, value, this.definition, this.progress, this.pose, this.order, this.autoAssist);
    }

    public SpiritState advance() {
        return new SpiritState(this.id, this.owner, this.definition, this.progress == Integer.MAX_VALUE ? this.progress : this.progress + 1, this.pose, this.order, this.autoAssist);
    }

    public SpiritState awaken(Identifier type, boolean automatic) {
        return new SpiritState(this.id, this.owner, Optional.of(type), this.progress, this.pose, this.order, automatic);
    }

    public SpiritState posed(Pose value) {
        return new SpiritState(this.id, this.owner, this.definition, this.progress, value, this.order, this.autoAssist);
    }

    public SpiritState ordered(FurnaceOrder value) {
        return new SpiritState(this.id, this.owner, this.definition, this.progress, this.pose, Optional.ofNullable(value), this.autoAssist);
    }

    public SpiritState assisting(boolean value) {
        return new SpiritState(this.id, this.owner, this.definition, this.progress, this.pose, this.order, value);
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
