package com.iafenvoy.psychic.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.resources.Identifier;

import java.util.Optional;

public record BlockSpiritData(Identifier type, SpiritState state, SpiritNames names,
                              Optional<FurnaceTrigger> furnaceTrigger,
                              SpiritGrowth growth) {
    public static final Codec<BlockSpiritData> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Identifier.CODEC.fieldOf("type").forGetter(BlockSpiritData::type),
            SpiritState.CODEC.fieldOf("state").forGetter(BlockSpiritData::state),
            SpiritNames.LIST_CODEC.optionalFieldOf("names", SpiritNames.EMPTY).forGetter(BlockSpiritData::names),
            FurnaceTrigger.CODEC.codec().optionalFieldOf("furnace_trigger").forGetter(BlockSpiritData::furnaceTrigger),
            SpiritGrowth.CODEC.fieldOf("growth").forGetter(BlockSpiritData::growth)
    ).apply(instance, BlockSpiritData::new));
}
