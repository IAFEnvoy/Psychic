package com.iafenvoy.psychic.registry;

import com.iafenvoy.psychic.Psychic;
import com.iafenvoy.psychic.data.action.AwakenAction;
import com.iafenvoy.psychic.data.action.RestoreManaAction;
import com.iafenvoy.saturn.data.action.ItemAction;
import com.iafenvoy.saturn.registry.SaturnResourceKeys;
import com.mojang.serialization.MapCodec;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

@SuppressWarnings("unused")
public final class PsychicItemActions {
    public static final DeferredRegister<MapCodec<? extends ItemAction>> REGISTRY = DeferredRegister.create(SaturnResourceKeys.ITEM_ACTION_TYPE, Psychic.MOD_ID);

    public static final DeferredHolder<MapCodec<? extends ItemAction>, MapCodec<AwakenAction>> AWAKEN = REGISTRY.register("awaken", () -> AwakenAction.CODEC);
    public static final DeferredHolder<MapCodec<? extends ItemAction>, MapCodec<RestoreManaAction>> RESTORE_SPIRIT_MANA = REGISTRY.register("restore_spirit_mana", () -> RestoreManaAction.CODEC);
}
