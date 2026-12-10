package com.iafenvoy.psychic;

import com.iafenvoy.jupiter.ConfigManager;
import com.iafenvoy.jupiter.ServerConfigManager.PermissionChecker;
import com.iafenvoy.psychic.config.PsychicServerConfig;
import com.iafenvoy.psychic.registry.*;
import com.iafenvoy.psychic.runtime.SpiritWheel;
import com.mojang.logging.LogUtils;
import net.minecraft.resources.Identifier;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import org.slf4j.Logger;

@Mod(Psychic.MOD_ID)
public final class Psychic {
    public static final String MOD_ID = "psychic";
    public static final Logger LOGGER = LogUtils.getLogger();

    public Psychic(IEventBus bus) {
        ConfigManager.getInstance().registerServerConfigHandler(PsychicServerConfig.INSTANCE, PermissionChecker.IS_OPERATOR);

        PsychicAbilityTypes.REGISTRY.register(bus);
        PsychicSpiritActionTypes.REGISTRY.register(bus);
        PsychicAnnotationProcessors.REGISTRY.register(bus);
        PsychicAttachments.REGISTRY.register(bus);
        PsychicBlockActions.REGISTRY.register(bus);
        PsychicBlockConditions.REGISTRY.register(bus);
        PsychicDataComponents.REGISTRY.register(bus);
        PsychicEntityActions.register(bus);
        PsychicEntityTypes.REGISTRY.register(bus);
        PsychicItemActions.REGISTRY.register(bus);
        PsychicItemConditions.REGISTRY.register(bus);
        PsychicItems.REGISTRY.register(bus);
        PsychicMenus.REGISTRY.register(bus);
        PsychicStorageTypes.REGISTRY.register(bus);
        PsychicTriggers.REGISTRY.register(bus);

        SpiritWheel.register();
    }

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(MOD_ID, path);
    }
}
