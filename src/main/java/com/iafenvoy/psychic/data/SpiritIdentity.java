package com.iafenvoy.psychic.data;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.UUIDUtil;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityReference;
import net.minecraft.world.entity.LivingEntity;

import java.util.Optional;
import java.util.UUID;

public record SpiritIdentity(UUID id, Optional<EntityReference<LivingEntity>> owner, Identifier definition,
                             SpiritNames names) {
    public static final MapCodec<SpiritIdentity> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            UUIDUtil.CODEC.fieldOf("id").forGetter(SpiritIdentity::id),
            EntityReference.<LivingEntity>codec().optionalFieldOf("owner").forGetter(SpiritIdentity::owner),
            Identifier.CODEC.fieldOf("definition").forGetter(SpiritIdentity::definition),
            SpiritNames.LIST_CODEC.optionalFieldOf("names", SpiritNames.EMPTY).forGetter(SpiritIdentity::names)
    ).apply(instance, SpiritIdentity::new));

    public boolean ownedBy(LivingEntity entity) {
        return this.ownedBy(entity.getUUID());
    }

    public boolean ownedBy(UUID entityId) {
        return this.owner.filter(reference -> reference.getUUID().equals(entityId)).isPresent();
    }

    public SpiritIdentity withNames(SpiritNames value) {
        return new SpiritIdentity(this.id, this.owner, this.definition, value);
    }
}
