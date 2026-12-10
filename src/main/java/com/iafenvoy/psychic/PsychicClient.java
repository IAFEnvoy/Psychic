package com.iafenvoy.psychic;

import com.iafenvoy.jupiter.render.screen.ConfigSelectScreen;
import com.iafenvoy.psychic.config.PsychicServerConfig;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;

@EventBusSubscriber(Dist.CLIENT)
public final class PsychicClient {
    @SubscribeEvent
    public static void init(FMLClientSetupEvent event) {
        event.getContainer().registerExtensionPoint(IConfigScreenFactory.class, (_, parent) -> ConfigSelectScreen.builder("config.psychic.server", parent).server(PsychicServerConfig.INSTANCE).build());
    }
}
