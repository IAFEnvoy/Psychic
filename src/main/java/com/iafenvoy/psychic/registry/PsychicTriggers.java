package com.iafenvoy.psychic.registry;

import com.iafenvoy.psychic.Psychic;
import com.iafenvoy.psychic.runtime.SpiritStorage;
import com.iafenvoy.saturn.data.trigger.Trigger;
import com.iafenvoy.saturn.data.trigger.builtin.BuiltinTrigger;
import com.iafenvoy.saturn.registry.SaturnResourceKeys;
import com.mojang.serialization.MapCodec;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

@SuppressWarnings("unused")
public final class PsychicTriggers {
    public static final DeferredRegister<MapCodec<? extends Trigger>> REGISTRY = DeferredRegister.create(SaturnResourceKeys.TRIGGER_TYPE, Psychic.MOD_ID);

    public static final DeferredHolder<MapCodec<? extends Trigger>, MapCodec<BuiltinTrigger>> LOOT_CAPTURED = REGISTRY.register(SpiritStorage.LOOT_CAPTURED.getPath(), () -> MapCodec.unit(new BuiltinTrigger(SpiritStorage.LOOT_CAPTURED)));
}
