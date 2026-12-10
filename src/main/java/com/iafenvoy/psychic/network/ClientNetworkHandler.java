package com.iafenvoy.psychic.network;

import com.iafenvoy.psychic.client.SpiritGrowthHud;
import com.iafenvoy.psychic.client.SpiritWheelClient;
import com.iafenvoy.psychic.data.material.MaterialAnnotationProcessor;
import com.iafenvoy.psychic.menu.CarrierTransferMenu;
import com.iafenvoy.psychic.network.payload.CarrierTransferPreview;
import com.iafenvoy.psychic.network.payload.SpiritGrowthS2CPayload;
import com.iafenvoy.psychic.network.payload.SpiritWheelS2CPayload;
import com.iafenvoy.psychic.network.payload.StructureReferencesS2CPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

@EventBusSubscriber(Dist.CLIENT)
public final class ClientNetworkHandler {
    private ClientNetworkHandler() {
    }

    @SubscribeEvent
    public static void registerPayloads(RegisterClientPayloadHandlersEvent event) {
        event.register(StructureReferencesS2CPayload.TYPE, ClientNetworkHandler::onStructureReferences);
        event.register(SpiritGrowthS2CPayload.TYPE, ClientNetworkHandler::onSpiritGrowth);
        event.register(SpiritWheelS2CPayload.TYPE, (payload, context) -> {
            if (Minecraft.getInstance().getConnection() == context.listener()) SpiritWheelClient.update(payload);
        });
        event.register(CarrierTransferPreview.TYPE, (payload, context) -> {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft.getConnection() == context.listener() && minecraft.player != null
                    && minecraft.player.containerMenu instanceof CarrierTransferMenu menu) menu.acceptPreview(payload);
        });
    }

    private static void onStructureReferences(StructureReferencesS2CPayload payload, IPayloadContext context) {
        if (context.listener() instanceof ClientPacketListener listener)
            MaterialAnnotationProcessor.syncStructures(listener, payload);
    }

    private static void onSpiritGrowth(SpiritGrowthS2CPayload payload, IPayloadContext context) {
        if (Minecraft.getInstance().getConnection() == context.listener())
            SpiritGrowthHud.update(payload);
    }
}
