package com.iafenvoy.psychic.registry;

import com.iafenvoy.psychic.Psychic;
import com.iafenvoy.psychic.api.SpiritAction;
import com.iafenvoy.psychic.module.builtin.*;
import com.mojang.serialization.MapCodec;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

@SuppressWarnings("unused")
public final class PsychicActionTypes {
    public static final DeferredRegister<MapCodec<? extends SpiritAction>> REGISTRY = DeferredRegister.create(PsychicRegistries.ACTION_TYPES, Psychic.MOD_ID);

    public static final DeferredHolder<MapCodec<? extends SpiritAction>, MapCodec<BasicActions.SetPose>> POSE = REGISTRY.register("pose", () -> BasicActions.SetPose.CODEC);
    public static final DeferredHolder<MapCodec<? extends SpiritAction>, MapCodec<BasicActions.Status>> STATUS = REGISTRY.register("status", () -> BasicActions.Status.CODEC);
    public static final DeferredHolder<MapCodec<? extends SpiritAction>, MapCodec<BasicActions.Say>> SAY = REGISTRY.register("say", () -> BasicActions.Say.CODEC);
    public static final DeferredHolder<MapCodec<? extends SpiritAction>, MapCodec<BasicActions.Assist>> ASSIST = REGISTRY.register("assist", () -> BasicActions.Assist.CODEC);
    public static final DeferredHolder<MapCodec<? extends SpiritAction>, MapCodec<BasicActions.Collect>> COLLECT = REGISTRY.register("collect", () -> BasicActions.Collect.CODEC);
    public static final DeferredHolder<MapCodec<? extends SpiritAction>, MapCodec<BasicActions.Mine>> MINE = REGISTRY.register("mine", () -> BasicActions.Mine.CODEC);
    public static final DeferredHolder<MapCodec<? extends SpiritAction>, MapCodec<BasicActions.Smelt>> SMELT = REGISTRY.register("smelt", () -> BasicActions.Smelt.CODEC);
    public static final DeferredHolder<MapCodec<? extends SpiritAction>, MapCodec<BasicActions.SmeltAll>> SMELT_ALL = REGISTRY.register("smelt_all", () -> BasicActions.SmeltAll.CODEC);
    public static final DeferredHolder<MapCodec<? extends SpiritAction>, MapCodec<BasicActions.FurnaceTriggerAction>> WATCH_SMELT = REGISTRY.register("watch_smelt", () -> BasicActions.FurnaceTriggerAction.INSTALL_CODEC);
    public static final DeferredHolder<MapCodec<? extends SpiritAction>, MapCodec<BasicActions.FurnaceTriggerAction>> UNWATCH_SMELT = REGISTRY.register("unwatch_smelt", () -> BasicActions.FurnaceTriggerAction.REMOVE_CODEC);
    public static final DeferredHolder<MapCodec<? extends SpiritAction>, MapCodec<BasicActions.FurnaceTriggerAction>> SMELT_WHEN_AVAILABLE = REGISTRY.register("smelt_when_available", () -> BasicActions.FurnaceTriggerAction.RUN_CODEC);
    public static final DeferredHolder<MapCodec<? extends SpiritAction>, MapCodec<BasicActions.Fetch>> FETCH = REGISTRY.register("fetch", () -> BasicActions.Fetch.CODEC);
    public static final DeferredHolder<MapCodec<? extends SpiritAction>, MapCodec<BasicActions.Follow>> FOLLOW = REGISTRY.register("follow", () -> BasicActions.Follow.CODEC);
    public static final DeferredHolder<MapCodec<? extends SpiritAction>, MapCodec<BasicActions.Wander>> WANDER = REGISTRY.register("wander", () -> BasicActions.Wander.CODEC);
    public static final DeferredHolder<MapCodec<? extends SpiritAction>, MapCodec<BasicActions.Cancel>> CANCEL = REGISTRY.register("cancel", () -> BasicActions.Cancel.CODEC);
    public static final DeferredHolder<MapCodec<? extends SpiritAction>, MapCodec<BlockInteractionAction>> BLOCK_INTERACTION = REGISTRY.register("block_interaction", () -> BlockInteractionAction.CODEC);
    public static final DeferredHolder<MapCodec<? extends SpiritAction>, MapCodec<ToolUseAbility.Action>> TOOL_USE = REGISTRY.register("tool_use", () -> ToolUseAbility.Action.CODEC);
    public static final DeferredHolder<MapCodec<? extends SpiritAction>, MapCodec<ShearingAbility.Action>> SHEARING = REGISTRY.register("shearing", () -> ShearingAbility.Action.CODEC);
    public static final DeferredHolder<MapCodec<? extends SpiritAction>, MapCodec<ContainerAbility.Action>> CONTAINER = REGISTRY.register("container", () -> ContainerAbility.Action.CODEC);
    public static final DeferredHolder<MapCodec<? extends SpiritAction>, MapCodec<RedstoneSensorAbility.Action>> REDSTONE_SENSOR = REGISTRY.register("redstone_sensor", () -> RedstoneSensorAbility.Action.CODEC);
    public static final DeferredHolder<MapCodec<? extends SpiritAction>, MapCodec<BlockPulseAbility.Action>> BLOCK_PULSE = REGISTRY.register("block_pulse", () -> BlockPulseAbility.Action.CODEC);
    public static final DeferredHolder<MapCodec<? extends SpiritAction>, MapCodec<JukeboxAbility.Action>> JUKEBOX = REGISTRY.register("jukebox", () -> JukeboxAbility.Action.CODEC);
    public static final DeferredHolder<MapCodec<? extends SpiritAction>, MapCodec<ScriptActions.Action>> SCRIPT = REGISTRY.register("script", () -> ScriptActions.Action.CODEC);
    public static final DeferredHolder<MapCodec<? extends SpiritAction>, MapCodec<ScriptActions.Scheduled>> SCRIPT_TASK = REGISTRY.register("script_task", () -> ScriptActions.Scheduled.CODEC);
}
