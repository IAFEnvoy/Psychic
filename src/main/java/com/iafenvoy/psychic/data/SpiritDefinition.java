package com.iafenvoy.psychic.data;

import com.iafenvoy.psychic.Psychic;
import com.iafenvoy.psychic.api.AttunementCondition;
import com.iafenvoy.psychic.api.SpiritTarget;
import com.iafenvoy.saturn.util.codec.MiscCodecs;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.entity.BlockEntityType;

import java.util.Optional;

public record SpiritDefinition(Optional<TagKey<Item>> itemTag, Optional<TagKey<BlockEntityType<?>>> blockEntityTag,
                               int priority, AttunementCondition condition, Identifier render,
                               Optional<Identifier> progressEvent, boolean autoAssist, int materialSearchRange,
                               SpiritNames addressAliases, Identifier growthProfile) {
    public static final int MAX_MATERIAL_SEARCH_RANGE = 16;
    public static final Codec<SpiritDefinition> CODEC = MiscCodecs.checked(RecordCodecBuilder.create(instance -> instance.group(
                    TagKey.codec(Registries.ITEM).optionalFieldOf("item_tag").forGetter(SpiritDefinition::itemTag),
                    TagKey.codec(Registries.BLOCK_ENTITY_TYPE).optionalFieldOf("block_entity_tag").forGetter(SpiritDefinition::blockEntityTag),
                    Codec.INT.optionalFieldOf("priority", 0).forGetter(SpiritDefinition::priority),
                    AttunementCondition.CODEC.fieldOf("condition").forGetter(SpiritDefinition::condition),
                    Identifier.CODEC.optionalFieldOf("render", Psychic.id("default")).forGetter(SpiritDefinition::render),
                    Identifier.CODEC.optionalFieldOf("progress_event").forGetter(SpiritDefinition::progressEvent),
                    Codec.BOOL.optionalFieldOf("auto_assist", true).forGetter(SpiritDefinition::autoAssist),
                    Codec.intRange(0, MAX_MATERIAL_SEARCH_RANGE).optionalFieldOf("material_search_range", 0)
                            .forGetter(SpiritDefinition::materialSearchRange),
                    SpiritNames.LIST_CODEC.optionalFieldOf("address_aliases", SpiritNames.EMPTY).forGetter(SpiritDefinition::addressAliases),
                    Identifier.CODEC.optionalFieldOf("growth_profile", Psychic.id("default")).forGetter(SpiritDefinition::growthProfile)
            ).apply(instance, SpiritDefinition::new)),
            definition -> definition.itemTag.isPresent() != definition.blockEntityTag.isPresent());

    public boolean matches(SpiritTarget target) {
        return switch (target) {
            case SpiritTarget.Carried carried -> this.itemTag.filter(carried.stack()::is).isPresent();
            case SpiritTarget.Fixed fixed -> this.blockEntityTag.filter(tag ->
                    BuiltInRegistries.BLOCK_ENTITY_TYPE.wrapAsHolder(fixed.blockEntity().getType()).is(tag)).isPresent();
        };
    }

}
