package com.iafenvoy.psychic.registry;

import com.iafenvoy.psychic.Psychic;
import com.iafenvoy.psychic.data.storage.SpiritStorages;
import com.iafenvoy.psychic.runtime.BlockSpiritTransfer;
import com.iafenvoy.saturn.data.storage.DataStorage;
import com.iafenvoy.saturn.registry.SaturnResourceKeys;
import com.mojang.serialization.MapCodec;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

@SuppressWarnings("unused")
public final class PsychicStorageTypes {
    public static final DeferredRegister<MapCodec<? extends DataStorage>> REGISTRY = DeferredRegister.create(SaturnResourceKeys.DATA_STORAGE_TYPE, Psychic.MOD_ID);

    public static final DeferredHolder<MapCodec<? extends DataStorage>, MapCodec<SpiritStorages.State>> STATE = REGISTRY.register("state", () -> SpiritStorages.State.CODEC);
    public static final DeferredHolder<MapCodec<? extends DataStorage>, MapCodec<SpiritStorages.Identity>> IDENTITY = REGISTRY.register("identity", () -> SpiritStorages.Identity.CODEC);
    public static final DeferredHolder<MapCodec<? extends DataStorage>, MapCodec<SpiritStorages.Cargo>> CARGO = REGISTRY.register("task_cargo", () -> SpiritStorages.Cargo.CODEC);
    public static final DeferredHolder<MapCodec<? extends DataStorage>, MapCodec<SpiritStorages.Inventory>> INVENTORY = REGISTRY.register("inventory", () -> SpiritStorages.Inventory.CODEC);
    public static final DeferredHolder<MapCodec<? extends DataStorage>, MapCodec<SpiritStorages.Order>> ORDER = REGISTRY.register("furnace_order", () -> SpiritStorages.Order.CODEC);
    public static final DeferredHolder<MapCodec<? extends DataStorage>, MapCodec<SpiritStorages.Trigger>> TRIGGER = REGISTRY.register("furnace_trigger", () -> SpiritStorages.Trigger.CODEC);

    public static final DeferredHolder<MapCodec<? extends DataStorage>, MapCodec<SpiritStorages.Achievements>> ACHIEVEMENTS = REGISTRY.register("achievements", () -> SpiritStorages.Achievements.CODEC);

    static {
        BlockSpiritTransfer.retainInBlock(SpiritStorages.FURNACE_ORDER);
    }
}
