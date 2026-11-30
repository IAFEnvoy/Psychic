package com.iafenvoy.psychic.registry;

import com.iafenvoy.psychic.Psychic;
import com.iafenvoy.psychic.data.action.AwakenAction;
import com.iafenvoy.psychic.data.action.RestoreManaAction;
import com.iafenvoy.saturn.data.action.BlockAction;
import com.iafenvoy.saturn.registry.SaturnResourceKeys;
import com.mojang.serialization.MapCodec;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

@SuppressWarnings("unused")
public final class PsychicBlockActions {
    public static final DeferredRegister<MapCodec<? extends BlockAction>> REGISTRY = DeferredRegister.create(SaturnResourceKeys.BLOCK_ACTION_TYPE, Psychic.MOD_ID);

    public static final DeferredHolder<MapCodec<? extends BlockAction>, MapCodec<AwakenAction>> AWAKEN = REGISTRY.register("awaken", () -> AwakenAction.CODEC);
    public static final DeferredHolder<MapCodec<? extends BlockAction>, MapCodec<RestoreManaAction>> RESTORE_SPIRIT_MANA = REGISTRY.register("restore_spirit_mana", () -> RestoreManaAction.CODEC);
}
