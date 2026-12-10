package com.iafenvoy.psychic.registry;

import com.iafenvoy.psychic.data.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.DataPackRegistryEvent;

@EventBusSubscriber
public final class PsychicDatapackRegistries {
    @SubscribeEvent
    public static void newDatapackRegistries(DataPackRegistryEvent.NewRegistry event) {
        event.dataPackRegistry(PsychicResourceKeys.BEHAVIOR, SpiritBehavior.CODEC);
        event.dataPackRegistry(PsychicResourceKeys.GROWTH_PROFILE, SpiritGrowthProfile.CODEC);
        event.dataPackRegistry(PsychicResourceKeys.SPIRIT_MODULE, SpiritModule.CODEC);
        event.dataPackRegistry(PsychicResourceKeys.MODULE_BINDING, SpiritModuleBinding.CODEC);
        event.dataPackRegistry(PsychicResourceKeys.SPIRIT, SpiritDefinition.CODEC);
        event.dataPackRegistry(PsychicResourceKeys.SPIRIT_ACHIEVEMENT, SpiritAchievement.CODEC);
        event.dataPackRegistry(PsychicResourceKeys.CARRIER_TRANSFER, CarrierTransferRule.CODEC);
    }
}
