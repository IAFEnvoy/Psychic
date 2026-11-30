package com.iafenvoy.psychic.registry;

import com.iafenvoy.psychic.api.SpiritAction;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.Registry;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.NewRegistryEvent;
import net.neoforged.neoforge.registries.RegistryBuilder;

@EventBusSubscriber
public final class PsychicRegistries {
    public static final Registry<MapCodec<? extends SpiritAction>> ACTION_TYPES = new RegistryBuilder<>(PsychicResourceKeys.ACTION_TYPE).create();

    @SubscribeEvent
    public static void newRegistries(NewRegistryEvent event) {
        event.register(ACTION_TYPES);
    }
}
