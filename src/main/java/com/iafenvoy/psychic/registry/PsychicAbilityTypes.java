package com.iafenvoy.psychic.registry;

import com.iafenvoy.psychic.Psychic;
import com.iafenvoy.psychic.data.ability.*;
import com.iafenvoy.saturn.data.ability.AbilityType;
import com.iafenvoy.saturn.registry.SaturnResourceKeys;
import com.mojang.serialization.MapCodec;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

@SuppressWarnings("unused")
public final class PsychicAbilityTypes {
    public static final DeferredRegister<MapCodec<? extends AbilityType>> REGISTRY = DeferredRegister.create(SaturnResourceKeys.ABILITY_TYPE, Psychic.MOD_ID);

    public static final DeferredHolder<MapCodec<? extends AbilityType>, MapCodec<StorageAbility>> STORAGE = REGISTRY.register("storage", () -> StorageAbility.CODEC);
    public static final DeferredHolder<MapCodec<? extends AbilityType>, MapCodec<StrikeAbility>> STRIKE = REGISTRY.register("strike", () -> StrikeAbility.CODEC);
    public static final DeferredHolder<MapCodec<? extends AbilityType>, MapCodec<GuardAbility>> GUARD = REGISTRY.register("guard", () -> GuardAbility.CODEC);
    public static final DeferredHolder<MapCodec<? extends AbilityType>, MapCodec<BlockInteractionAbility>> BLOCK_INTERACTION = REGISTRY.register("block_interaction", () -> BlockInteractionAbility.CODEC);
    public static final DeferredHolder<MapCodec<? extends AbilityType>, MapCodec<ToolUseAbility>> TOOL_USE = REGISTRY.register("tool_use", () -> ToolUseAbility.CODEC);
    public static final DeferredHolder<MapCodec<? extends AbilityType>, MapCodec<ShearingAbility>> SHEARING = REGISTRY.register("shearing", () -> ShearingAbility.CODEC);
    public static final DeferredHolder<MapCodec<? extends AbilityType>, MapCodec<ContainerAbility>> CONTAINER = REGISTRY.register("container", () -> ContainerAbility.CODEC);
    public static final DeferredHolder<MapCodec<? extends AbilityType>, MapCodec<RedstoneSensorAbility>> REDSTONE_SENSOR = REGISTRY.register("redstone_sensor", () -> RedstoneSensorAbility.CODEC);
    public static final DeferredHolder<MapCodec<? extends AbilityType>, MapCodec<BlockPulseAbility>> BLOCK_PULSE = REGISTRY.register("block_pulse", () -> BlockPulseAbility.CODEC);
    public static final DeferredHolder<MapCodec<? extends AbilityType>, MapCodec<JukeboxAbility>> JUKEBOX = REGISTRY.register("jukebox", () -> JukeboxAbility.CODEC);
}
