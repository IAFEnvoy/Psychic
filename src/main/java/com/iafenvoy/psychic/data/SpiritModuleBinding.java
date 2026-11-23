package com.iafenvoy.psychic.data;

import com.iafenvoy.psychic.registry.PsychicResourceKeys;
import com.iafenvoy.saturn.util.codec.MiscCodecs;
import com.iafenvoy.saturn.util.codec.RegistryCodecs;
import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntityType;

import java.util.List;
import java.util.Optional;

public record SpiritModuleBinding(Optional<Either<Holder<EntityType<?>>, TagKey<EntityType<?>>>> entityType,
                                  Optional<Either<Holder<BlockEntityType<?>>, TagKey<BlockEntityType<?>>>> blockEntityType,
                                  Optional<TagKey<Item>> itemTag,
                                  List<Either<Holder<SpiritModule>, TagKey<SpiritModule>>> modules) {
    public static final Codec<SpiritModuleBinding> CODEC = MiscCodecs.checked(RecordCodecBuilder.create(instance -> instance.group(
            RegistryCodecs.holderOrTag(Registries.ENTITY_TYPE).optionalFieldOf("entity_type").forGetter(SpiritModuleBinding::entityType),
            RegistryCodecs.holderOrTag(Registries.BLOCK_ENTITY_TYPE).optionalFieldOf("block_entity_type").forGetter(SpiritModuleBinding::blockEntityType),
            TagKey.codec(Registries.ITEM).optionalFieldOf("item_tag").forGetter(SpiritModuleBinding::itemTag),
            RegistryCodecs.holderOrTag(PsychicResourceKeys.SPIRIT_MODULE).listOf(1, 256)
                    .fieldOf("modules").forGetter(SpiritModuleBinding::modules)
    ).apply(instance, SpiritModuleBinding::new)), binding ->
            binding.entityType().isPresent() != binding.blockEntityType().isPresent()
                    && (binding.itemTag().isEmpty() || binding.entityType().isPresent()));

    public SpiritModuleBinding {
        modules = List.copyOf(modules);
    }

    public boolean matchesEntity(Holder<EntityType<?>> type, ItemStack stack) {
        return this.entityType.filter(selector -> matches(selector, type)).isPresent()
                && (this.itemTag.isEmpty() || stack.is(this.itemTag.get()));
    }

    public boolean matchesBlockEntity(Holder<BlockEntityType<?>> type) {
        return this.blockEntityType.filter(selector -> matches(selector, type)).isPresent();
    }

    private static <T> boolean matches(Either<Holder<T>, TagKey<T>> selector, Holder<T> actual) {
        return selector.map(expected -> expected.value() == actual.value(), actual::is);
    }
}
