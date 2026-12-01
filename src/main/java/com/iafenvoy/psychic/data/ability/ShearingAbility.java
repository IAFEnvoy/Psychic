package com.iafenvoy.psychic.data.ability;

import com.iafenvoy.saturn.data.ability.AbilityType;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;

import java.util.Optional;

public record ShearingAbility(Optional<TagKey<EntityType<?>>> entityTag) implements AbilityType {
    public static final MapCodec<ShearingAbility> CODEC = TagKey.codec(Registries.ENTITY_TYPE)
            .optionalFieldOf("entity_tag").xmap(ShearingAbility::new, ShearingAbility::entityTag);

    @Override
    public MapCodec<ShearingAbility> codec() {
        return CODEC;
    }
}
