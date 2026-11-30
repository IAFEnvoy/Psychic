package com.iafenvoy.psychic.registry;

import com.iafenvoy.psychic.Psychic;
import com.iafenvoy.psychic.data.condition.AwakenedCondition;
import com.iafenvoy.psychic.data.condition.ManaCondition;
import com.iafenvoy.psychic.data.condition.OwnedByCondition;
import com.iafenvoy.saturn.data.condition.BlockCondition;
import com.iafenvoy.saturn.registry.SaturnResourceKeys;
import com.mojang.serialization.MapCodec;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

@SuppressWarnings("unused")
public final class PsychicBlockConditions {
    public static final DeferredRegister<MapCodec<? extends BlockCondition>> REGISTRY = DeferredRegister.create(SaturnResourceKeys.BLOCK_CONDITION_TYPE, Psychic.MOD_ID);

    public static final DeferredHolder<MapCodec<? extends BlockCondition>, MapCodec<AwakenedCondition>> AWAKENED = REGISTRY.register("awakened", () -> AwakenedCondition.CODEC);
    public static final DeferredHolder<MapCodec<? extends BlockCondition>, MapCodec<OwnedByCondition>> OWNED_BY = REGISTRY.register("owned_by", () -> OwnedByCondition.CODEC);
    public static final DeferredHolder<MapCodec<? extends BlockCondition>, MapCodec<ManaCondition>> SPIRIT_MANA = REGISTRY.register("spirit_mana", () -> ManaCondition.CODEC);
}
