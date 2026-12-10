package com.iafenvoy.psychic.registry;

import com.iafenvoy.psychic.Psychic;
import com.iafenvoy.psychic.api.SpiritAction;
import com.iafenvoy.psychic.data.spirit.builtin.*;
import com.mojang.serialization.MapCodec;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

@SuppressWarnings("unused")
public final class PsychicSpiritActionTypes {
    public static final DeferredRegister<MapCodec<? extends SpiritAction>> REGISTRY = DeferredRegister.create(PsychicRegistries.ACTION_TYPES, Psychic.MOD_ID);

    public static final DeferredHolder<MapCodec<? extends SpiritAction>, MapCodec<SetPoseAction>> POSE = REGISTRY.register("pose", () -> SetPoseAction.CODEC);
    public static final DeferredHolder<MapCodec<? extends SpiritAction>, MapCodec<StatusAction>> STATUS = REGISTRY.register("status", () -> StatusAction.CODEC);
    public static final DeferredHolder<MapCodec<? extends SpiritAction>, MapCodec<EquipSpiritAction>> EQUIP = REGISTRY.register("equip", () -> EquipSpiritAction.CODEC);
    public static final DeferredHolder<MapCodec<? extends SpiritAction>, MapCodec<WatchThreatsAction>> WATCH_THREATS = REGISTRY.register("watch_threats", () -> WatchThreatsAction.CODEC);
    public static final DeferredHolder<MapCodec<? extends SpiritAction>, MapCodec<MineVeinAction>> MINE_VEIN = REGISTRY.register("mine_vein", () -> MineVeinAction.CODEC);
    public static final DeferredHolder<MapCodec<? extends SpiritAction>, MapCodec<NotifySmeltAction>> NOTIFY_SMELT = REGISTRY.register("notify_smelt", () -> NotifySmeltAction.CODEC);
    public static final DeferredHolder<MapCodec<? extends SpiritAction>, MapCodec<SayAction>> SAY = REGISTRY.register("say", () -> SayAction.CODEC);
    public static final DeferredHolder<MapCodec<? extends SpiritAction>, MapCodec<AssistAction>> ASSIST = REGISTRY.register("assist", () -> AssistAction.CODEC);
    public static final DeferredHolder<MapCodec<? extends SpiritAction>, MapCodec<CollectAction>> COLLECT = REGISTRY.register("collect", () -> CollectAction.CODEC);
    public static final DeferredHolder<MapCodec<? extends SpiritAction>, MapCodec<MineAction>> MINE = REGISTRY.register("mine", () -> MineAction.CODEC);
    public static final DeferredHolder<MapCodec<? extends SpiritAction>, MapCodec<SmeltAction>> SMELT = REGISTRY.register("smelt", () -> SmeltAction.CODEC);
    public static final DeferredHolder<MapCodec<? extends SpiritAction>, MapCodec<SmeltAllAction>> SMELT_ALL = REGISTRY.register("smelt_all", () -> SmeltAllAction.CODEC);
    public static final DeferredHolder<MapCodec<? extends SpiritAction>, MapCodec<WatchSmeltAction>> WATCH_SMELT = REGISTRY.register("watch_smelt", () -> WatchSmeltAction.CODEC);
    public static final DeferredHolder<MapCodec<? extends SpiritAction>, MapCodec<UnwatchSmeltAction>> UNWATCH_SMELT = REGISTRY.register("unwatch_smelt", () -> UnwatchSmeltAction.CODEC);
    public static final DeferredHolder<MapCodec<? extends SpiritAction>, MapCodec<SmeltWhenAvailableAction>> SMELT_WHEN_AVAILABLE = REGISTRY.register("smelt_when_available", () -> SmeltWhenAvailableAction.CODEC);
    public static final DeferredHolder<MapCodec<? extends SpiritAction>, MapCodec<FetchAction>> FETCH = REGISTRY.register("fetch", () -> FetchAction.CODEC);
    public static final DeferredHolder<MapCodec<? extends SpiritAction>, MapCodec<FollowAction>> FOLLOW = REGISTRY.register("follow", () -> FollowAction.CODEC);
    public static final DeferredHolder<MapCodec<? extends SpiritAction>, MapCodec<WanderAction>> WANDER = REGISTRY.register("wander", () -> WanderAction.CODEC);
    public static final DeferredHolder<MapCodec<? extends SpiritAction>, MapCodec<CancelAction>> CANCEL = REGISTRY.register("cancel", () -> CancelAction.CODEC);
    public static final DeferredHolder<MapCodec<? extends SpiritAction>, MapCodec<BlockInteractionAction>> BLOCK_INTERACTION = REGISTRY.register("block_interaction", () -> BlockInteractionAction.CODEC);
    public static final DeferredHolder<MapCodec<? extends SpiritAction>, MapCodec<ToolUseAction>> TOOL_USE = REGISTRY.register("tool_use", () -> ToolUseAction.CODEC);
    public static final DeferredHolder<MapCodec<? extends SpiritAction>, MapCodec<ShearingAction>> SHEARING = REGISTRY.register("shearing", () -> ShearingAction.CODEC);
    public static final DeferredHolder<MapCodec<? extends SpiritAction>, MapCodec<ContainerAction>> CONTAINER = REGISTRY.register("container", () -> ContainerAction.CODEC);
    public static final DeferredHolder<MapCodec<? extends SpiritAction>, MapCodec<RedstoneSensorAction>> REDSTONE_SENSOR = REGISTRY.register("redstone_sensor", () -> RedstoneSensorAction.CODEC);
    public static final DeferredHolder<MapCodec<? extends SpiritAction>, MapCodec<BlockPulseAction>> BLOCK_PULSE = REGISTRY.register("block_pulse", () -> BlockPulseAction.CODEC);
    public static final DeferredHolder<MapCodec<? extends SpiritAction>, MapCodec<JukeboxAction>> JUKEBOX = REGISTRY.register("jukebox", () -> JukeboxAction.CODEC);
    public static final DeferredHolder<MapCodec<? extends SpiritAction>, MapCodec<ScriptAction>> SCRIPT = REGISTRY.register("script", () -> ScriptAction.CODEC);
    public static final DeferredHolder<MapCodec<? extends SpiritAction>, MapCodec<ScriptTaskAction>> SCRIPT_TASK = REGISTRY.register("script_task", () -> ScriptTaskAction.CODEC);
}
