package com.iafenvoy.psychic.registry;

import com.iafenvoy.psychic.Psychic;
import com.iafenvoy.psychic.data.action.SpiritMessageAction;
import com.iafenvoy.saturn.data.action.BiEntityAction;
import com.iafenvoy.saturn.data.action.EntityAction;
import com.iafenvoy.saturn.registry.SaturnResourceKeys;
import com.mojang.serialization.MapCodec;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class PsychicEntityActions {
    public static void register(IEventBus bus) {
        DeferredRegister<MapCodec<? extends EntityAction>> entity = DeferredRegister.create(SaturnResourceKeys.ENTITY_ACTION_TYPE, Psychic.MOD_ID);
        DeferredRegister<MapCodec<? extends BiEntityAction>> biEntity = DeferredRegister.create(SaturnResourceKeys.BI_ENTITY_ACTION_TYPE, Psychic.MOD_ID);
        entity.register("spirit_message", () -> SpiritMessageAction.CODEC);
        biEntity.register("spirit_message", () -> SpiritMessageAction.CODEC);
        entity.register(bus);
        biEntity.register(bus);
    }
}
