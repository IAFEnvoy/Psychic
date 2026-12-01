package com.iafenvoy.psychic.data.ability;

import com.iafenvoy.saturn.data.ability.AbilityType;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.HolderSet;
import net.minecraft.core.RegistryCodecs;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.Block;

public record BlockPulseAbility(HolderSet<Block> blocks) implements AbilityType {
    public static final MapCodec<BlockPulseAbility> CODEC = RegistryCodecs.homogeneousList(Registries.BLOCK)
            .fieldOf("blocks").xmap(BlockPulseAbility::new, BlockPulseAbility::blocks);

    @Override
    public MapCodec<BlockPulseAbility> codec() {
        return CODEC;
    }
}
