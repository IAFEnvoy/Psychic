package com.iafenvoy.psychic.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.Ingredient;

import java.util.Optional;

public record CarrierTransferRule(TagKey<Item> source, TagKey<Item> target, int priority, Material medium,
                                  Optional<Material> recovery) {
    public static final Codec<CarrierTransferRule> CODEC = RecordCodecBuilder.create(i -> i.group(
            TagKey.codec(Registries.ITEM).fieldOf("source_item_tag").forGetter(CarrierTransferRule::source),
            TagKey.codec(Registries.ITEM).fieldOf("target_item_tag").forGetter(CarrierTransferRule::target),
            Codec.INT.optionalFieldOf("priority", 0).forGetter(CarrierTransferRule::priority),
            Material.CODEC.fieldOf("medium").forGetter(CarrierTransferRule::medium),
            Material.CODEC.optionalFieldOf("recovery").forGetter(CarrierTransferRule::recovery)
    ).apply(i, CarrierTransferRule::new));

    public record Material(Ingredient ingredient, int count) {
        public static final Codec<Material> CODEC = RecordCodecBuilder.create(i -> i.group(
                Ingredient.CODEC.fieldOf("ingredient").forGetter(Material::ingredient),
                Codec.intRange(1, 99).optionalFieldOf("count", 1).forGetter(Material::count)
        ).apply(i, Material::new));
    }
}
