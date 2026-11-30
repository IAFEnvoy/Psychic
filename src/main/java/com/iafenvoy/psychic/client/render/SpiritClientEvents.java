package com.iafenvoy.psychic.client.render;

import com.iafenvoy.psychic.Psychic;
import com.iafenvoy.psychic.registry.PsychicEntityTypes;
import net.minecraft.client.renderer.entity.ThrownItemRenderer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.AddClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

@EventBusSubscriber(Dist.CLIENT)
public final class SpiritClientEvents {
    private SpiritClientEvents() {
    }

    @SubscribeEvent
    public static void resources(AddClientReloadListenersEvent event) {
        event.addListener(Psychic.id("spirit_render"), SpiritRenderProfiles.INSTANCE);
    }

    @SubscribeEvent
    public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(PsychicEntityTypes.SPIRIT_ENTITY.get(), SpiritEntityRenderer::new);
        event.registerEntityRenderer(PsychicEntityTypes.MATERIAL_TRANSFER.get(),
                context -> new ThrownItemRenderer<>(context, 0.85f, false));
    }
}
