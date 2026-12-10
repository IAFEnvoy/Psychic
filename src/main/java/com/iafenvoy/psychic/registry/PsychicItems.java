package com.iafenvoy.psychic.registry;

import com.iafenvoy.psychic.Psychic;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class PsychicItems {
    public static final DeferredRegister.Items REGISTRY = DeferredRegister.createItems(Psychic.MOD_ID);
    public static final DeferredItem<Item> SPIRIT_FRAGMENT =
            REGISTRY.registerSimpleItem("spirit_fragment", properties -> properties.stacksTo(1));
}
