package com.iafenvoy.psychic.data.ability;

import com.iafenvoy.saturn.data.ability.AbilityType;
import com.mojang.serialization.MapCodec;
import net.neoforged.neoforge.common.ItemAbility;

import java.util.List;

public record ToolUseAbility(List<ItemAbility> itemAbilities) implements AbilityType {
    public static final MapCodec<ToolUseAbility> CODEC = ItemAbility.CODEC.listOf(1, 32).fieldOf("item_abilities").xmap(ToolUseAbility::new, ToolUseAbility::itemAbilities);

    @Override
    public MapCodec<ToolUseAbility> codec() {
        return CODEC;
    }
}
