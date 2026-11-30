package com.iafenvoy.psychic.registry;

import com.iafenvoy.psychic.Psychic;
import com.iafenvoy.psychic.data.storage.SpiritData;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class PsychicDataComponents {
    public static final DeferredRegister.DataComponents REGISTRY = DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, Psychic.MOD_ID);

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<SpiritData>> SPIRIT_DATA =
            REGISTRY.registerComponentType("spirit_data", builder -> builder.persistent(SpiritData.CODEC));
}
