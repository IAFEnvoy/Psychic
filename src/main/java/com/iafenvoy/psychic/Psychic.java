package com.iafenvoy.psychic;

import com.iafenvoy.psychic.registry.PsychicRegistries;
import com.iafenvoy.psychic.spirit.SpiritTaskRouter;
import com.mojang.logging.LogUtils;
import net.minecraft.resources.Identifier;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import org.slf4j.Logger;

@Mod(Psychic.MOD_ID)
public final class Psychic {
    public static final String MOD_ID = "psychic";
    public static final Logger LOGGER = LogUtils.getLogger();

    public Psychic(IEventBus bus, ModContainer container) {
        PsychicRegistries.register(bus);
        container.registerConfig(ModConfig.Type.COMMON, SpiritTaskRouter.CONFIG, "psychic-ai.toml");
    }

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(MOD_ID, path);
    }
}
