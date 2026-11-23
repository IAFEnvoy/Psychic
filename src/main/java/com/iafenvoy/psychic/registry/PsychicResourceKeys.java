package com.iafenvoy.psychic.registry;

import com.iafenvoy.psychic.Psychic;
import com.iafenvoy.psychic.api.AttunementCondition;
import com.iafenvoy.psychic.api.SpiritAction;
import com.iafenvoy.psychic.data.*;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;

public final class PsychicResourceKeys {
    public static final ResourceKey<Registry<MapCodec<? extends SpiritAction>>> ACTION_TYPE = key("action_type");
    public static final ResourceKey<Registry<MapCodec<? extends AttunementCondition>>> CONDITION_TYPE = key("condition_type");
    public static final ResourceKey<Registry<SpiritDefinition>> SPIRIT = key("spirit");
    public static final ResourceKey<Registry<SpiritBehavior>> BEHAVIOR = key("behavior");
    public static final ResourceKey<Registry<SpiritGrowthProfile>> GROWTH_PROFILE = key("growth_profile");
    public static final ResourceKey<Registry<SpiritModule>> SPIRIT_MODULE = key("spirit_module");
    public static final ResourceKey<Registry<SpiritModuleBinding>> MODULE_BINDING = key("module_binding");
    public static final ResourceKey<Registry<MaterialLanguage>> MATERIAL_LANGUAGE = key("material_language");

    private PsychicResourceKeys() {
    }

    private static <T> ResourceKey<Registry<T>> key(String path) {
        return ResourceKey.createRegistryKey(Psychic.id(path));
    }
}
