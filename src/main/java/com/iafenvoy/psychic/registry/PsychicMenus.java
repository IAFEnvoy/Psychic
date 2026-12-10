package com.iafenvoy.psychic.registry;

import com.iafenvoy.psychic.Psychic;
import com.iafenvoy.psychic.menu.CarrierTransferMenu;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.MenuType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class PsychicMenus {
    public static final DeferredRegister<MenuType<?>> REGISTRY = DeferredRegister.create(Registries.MENU, Psychic.MOD_ID);
    public static final DeferredHolder<MenuType<?>, MenuType<CarrierTransferMenu>> CARRIER_TRANSFER =
            REGISTRY.register("carrier_transfer", () -> new MenuType<>(CarrierTransferMenu::new, FeatureFlags.DEFAULT_FLAGS));
}
