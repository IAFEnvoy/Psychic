package com.iafenvoy.psychic.network;

import com.iafenvoy.psychic.network.payload.CarrierTransferPreview;
import com.iafenvoy.psychic.network.payload.SpiritCallC2SPayload;
import com.iafenvoy.psychic.network.payload.SpiritGrowthS2CPayload;
import com.iafenvoy.psychic.network.payload.SpiritWheelS2CPayload;
import com.iafenvoy.psychic.network.payload.StructureReferencesS2CPayload;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

@EventBusSubscriber
public final class NetworkManager {
    private NetworkManager() {
    }

    @SubscribeEvent
    public static void registerPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("4").optional()
                .playToServer(SpiritCallC2SPayload.TYPE, SpiritCallC2SPayload.STREAM_CODEC, ServerNetworkHandler::accept)
                .playToClient(StructureReferencesS2CPayload.TYPE, StructureReferencesS2CPayload.STREAM_CODEC)
                .versioned("1")
                .playToClient(SpiritGrowthS2CPayload.TYPE, SpiritGrowthS2CPayload.STREAM_CODEC)
                .playToClient(SpiritWheelS2CPayload.TYPE, SpiritWheelS2CPayload.STREAM_CODEC)
                .playToClient(CarrierTransferPreview.TYPE, CarrierTransferPreview.STREAM_CODEC);
    }
}
