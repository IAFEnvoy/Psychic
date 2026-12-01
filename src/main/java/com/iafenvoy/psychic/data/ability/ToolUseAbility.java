package com.iafenvoy.psychic.data.ability;

import com.iafenvoy.saturn.data.ability.AbilityType;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import net.neoforged.neoforge.common.ItemAbility;

import java.util.List;

public record ToolUseAbility(List<ItemAbility> itemAbilities) implements AbilityType {
    public static final Codec<ItemAbility> ITEM_ABILITY_CODEC = Codec.STRING.xmap(ItemAbility::get, ItemAbility::name);
    public static final MapCodec<ToolUseAbility> CODEC = ITEM_ABILITY_CODEC
            .listOf(1, 32).fieldOf("item_abilities").xmap(ToolUseAbility::new, ToolUseAbility::itemAbilities);

    @Override
    public MapCodec<ToolUseAbility> codec() {
        return CODEC;
    }
}
