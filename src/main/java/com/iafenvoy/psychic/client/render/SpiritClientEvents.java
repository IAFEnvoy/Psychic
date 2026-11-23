package com.iafenvoy.psychic.client.render;

import com.iafenvoy.psychic.Psychic;
import com.iafenvoy.psychic.registry.PsychicRegistries;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.ThrownItemRenderer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.world.entity.player.PlayerModelType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.AddClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

@EventBusSubscriber(modid = Psychic.MOD_ID, value = Dist.CLIENT)
public final class SpiritClientEvents {
    private SpiritClientEvents() {
    }

    @SubscribeEvent
    public static void resources(AddClientReloadListenersEvent event) {
        event.addListener(Psychic.id("spirit_render"), SpiritRenderProfiles.INSTANCE);
    }

    @SubscribeEvent
    public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(PsychicRegistries.SPIRIT_ENTITY.get(), SpiritEntityRenderer::new);
        event.registerEntityRenderer(PsychicRegistries.MATERIAL_TRANSFER.get(),
                context -> new ThrownItemRenderer<>(context, 0.85f, false));
    }

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.AddLayers event) {
        for (PlayerModelType skin : event.getSkins()) {
            AvatarRenderer<AbstractClientPlayer> renderer = event.getPlayerRenderer(skin);
            if (renderer != null) renderer.addLayer(new SpiritLayer(renderer));
        }
    }
}
