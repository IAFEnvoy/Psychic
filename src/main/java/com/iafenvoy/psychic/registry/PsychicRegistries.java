package com.iafenvoy.psychic.registry;

import com.iafenvoy.psychic.Psychic;
import com.iafenvoy.psychic.api.AttunementCondition;
import com.iafenvoy.psychic.api.SpiritAction;
import com.iafenvoy.psychic.data.*;
import com.iafenvoy.psychic.entity.MaterialTransferEntity;
import com.iafenvoy.psychic.entity.SpiritEntity;
import com.iafenvoy.psychic.module.builtin.*;
import com.iafenvoy.psychic.spirit.FurnaceWork;
import com.iafenvoy.psychic.spirit.SpiritStorage;
import com.iafenvoy.psychic.task.TaskScheduler;
import com.iafenvoy.saturn.data.ability.AbilityType;
import com.iafenvoy.saturn.data.trigger.Trigger;
import com.iafenvoy.saturn.data.trigger.builtin.BuiltinTrigger;
import com.iafenvoy.saturn.registry.SaturnResourceKeys;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.component.ItemContainerContents;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.registries.*;

import java.util.*;

public final class PsychicRegistries {
    public static final Registry<MapCodec<? extends SpiritAction>> ACTION_TYPES = new RegistryBuilder<>(PsychicResourceKeys.ACTION_TYPE).create();
    public static final Registry<MapCodec<? extends AttunementCondition>> CONDITION_TYPES = new RegistryBuilder<>(PsychicResourceKeys.CONDITION_TYPE).create();

    private static final DeferredRegister<MapCodec<? extends SpiritAction>> ACTIONS =
            DeferredRegister.create(PsychicResourceKeys.ACTION_TYPE, Psychic.MOD_ID);
    private static final DeferredRegister<MapCodec<? extends AttunementCondition>> CONDITIONS =
            DeferredRegister.create(PsychicResourceKeys.CONDITION_TYPE, Psychic.MOD_ID);
    private static final DeferredRegister.DataComponents COMPONENTS = DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, Psychic.MOD_ID);
    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS = DeferredRegister.create(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, Psychic.MOD_ID);
    private static final DeferredRegister.Entities ENTITIES = DeferredRegister.createEntities(Psychic.MOD_ID);
    private static final DeferredRegister<MapCodec<? extends AbilityType>> ABILITY_TYPES =
            DeferredRegister.create(SaturnResourceKeys.ABILITY_TYPE, Psychic.MOD_ID);
    private static final DeferredRegister<MapCodec<? extends Trigger>> TRIGGER_TYPES =
            DeferredRegister.create(SaturnResourceKeys.TRIGGER_TYPE, Psychic.MOD_ID);

    public static final DeferredHolder<EntityType<?>, EntityType<SpiritEntity>> SPIRIT_ENTITY =
            ENTITIES.registerEntityType("spirit", SpiritEntity::new, MobCategory.MISC,
                    builder -> builder.sized(0.45f, 0.45f).noSave().noSummon().noLootTable().clientTrackingRange(8).updateInterval(1));
    public static final DeferredHolder<EntityType<?>, EntityType<MaterialTransferEntity>> MATERIAL_TRANSFER =
            ENTITIES.registerEntityType("material_transfer", MaterialTransferEntity::new, MobCategory.MISC,
                    builder -> builder.sized(0.25f, 0.25f).noSave().noSummon().noLootTable().clientTrackingRange(8).updateInterval(1));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<SpiritState>> ITEM_SPIRIT =
            COMPONENTS.registerComponentType("spirit", builder -> builder.persistent(SpiritState.CODEC));
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<SpiritGrowth>> ITEM_GROWTH =
            COMPONENTS.registerComponentType("growth", builder -> builder.persistent(SpiritGrowth.CODEC));
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<BlockSpiritData>> BLOCK_SPIRIT_ITEM =
            COMPONENTS.registerComponentType("block_spirit", builder -> builder.persistent(BlockSpiritData.CODEC));
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<SpiritNames>> ITEM_SPIRIT_NAMES =
            COMPONENTS.registerComponentType("spirit_names", builder -> builder.persistent(SpiritNames.MAP_CODEC.codec()));
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<List<TaskCargo>>> TASK_CARGO =
            COMPONENTS.registerComponentType("task_cargo", builder -> builder.persistent(TaskCargo.CONTENTS_CODEC));
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<ItemContainerContents>> ITEM_STORAGE =
            COMPONENTS.registerComponentType("storage", builder -> builder.persistent(SpiritStorage.CODEC));
    public static final DeferredHolder<AttachmentType<?>, AttachmentType<SpiritState>> BLOCK_SPIRIT =
            ATTACHMENTS.register("block_spirit", () -> AttachmentType.<SpiritState>builder(() -> {
                throw new IllegalStateException("Read block spirits with getExistingData");
            }).serialize(SpiritState.MAP_CODEC).build());
    public static final DeferredHolder<AttachmentType<?>, AttachmentType<SpiritNames>> BLOCK_SPIRIT_NAMES =
            ATTACHMENTS.register("block_spirit_names", () -> AttachmentType.builder(() -> SpiritNames.EMPTY)
                    .serialize(SpiritNames.MAP_CODEC).build());
    public static final DeferredHolder<AttachmentType<?>, AttachmentType<SpiritGrowth>> BLOCK_GROWTH =
            ATTACHMENTS.register("block_growth", () -> AttachmentType.builder(() -> new SpiritGrowth(0, 0))
                    .serialize(SpiritGrowth.MAP_CODEC).build());
    public static final DeferredHolder<AttachmentType<?>, AttachmentType<FurnaceWork.PendingLoad>> FURNACE_LOAD =
            ATTACHMENTS.register("furnace_load", () -> AttachmentType.<FurnaceWork.PendingLoad>builder(() -> {
                throw new IllegalStateException("Read pending furnace loads with getExistingData");
            }).build());
    public static final DeferredHolder<AttachmentType<?>, AttachmentType<FurnaceTrigger>> FURNACE_TRIGGER =
            ATTACHMENTS.register("furnace_trigger", () -> AttachmentType.<FurnaceTrigger>builder(() -> {
                throw new IllegalStateException("Read furnace triggers with getExistingData");
            }).serialize(FurnaceTrigger.CODEC).build());
    public static final DeferredHolder<AttachmentType<?>, AttachmentType<List<SpiritVisual>>> SPIRIT_VISUALS =
            ATTACHMENTS.register("spirit_visuals", () -> AttachmentType.<List<SpiritVisual>>builder(() -> List.of())
                    .sync(SpiritVisual.STREAM_CODEC.apply(ByteBufCodecs.list(4))).build());

    public static final DeferredHolder<AttachmentType<?>, AttachmentType<Optional<UUID>>> SELECTION =
            ATTACHMENTS.register("selection", () -> AttachmentType.<Optional<UUID>>builder(Optional::empty).build());
    public static final DeferredHolder<AttachmentType<?>, AttachmentType<List<SpiritFlight>>> FLYING_SPIRITS =
            ATTACHMENTS.register("flying_spirits", () -> AttachmentType.<List<SpiritFlight>>builder(() -> new ArrayList<>())
                    .serialize(SpiritFlight.FLIGHTS_CODEC).copyOnDeath().build());

    private PsychicRegistries() {
    }

    public static final DeferredHolder<AttachmentType<?>, AttachmentType<TaskScheduler>> BLOCK_TASKS =
            ATTACHMENTS.register("block_tasks", () -> AttachmentType.builder(TaskScheduler::new).build());
    public static final DeferredHolder<AttachmentType<?>, AttachmentType<Identifier>> FURNACE_BULK_TASK =
            ATTACHMENTS.register("furnace_bulk_task", () -> AttachmentType.<Identifier>builder(() -> {
                throw new IllegalStateException("Read bulk furnace tasks with getExistingData");
            }).build());
    public static final DeferredHolder<AttachmentType<?>, AttachmentType<Map<Identifier, Long>>> TASK_TRIGGER_COOLDOWNS =
            ATTACHMENTS.register("task_trigger_cooldowns", () -> AttachmentType.<Map<Identifier, Long>>builder(() -> new HashMap<>()).build());

    public static void register(IEventBus bus) {
        bus.addListener(PsychicRegistries::registries);
        bus.addListener(PsychicRegistries::dataPacks);
        bus.addListener((EntityAttributeCreationEvent event) -> event.put(SPIRIT_ENTITY.get(), SpiritEntity.createMobAttributes().build()));
        ACTIONS.register("pose", () -> BasicActions.SetPose.CODEC);
        ACTIONS.register("status", () -> BasicActions.Status.CODEC);
        ACTIONS.register("say", () -> BasicActions.Say.CODEC);
        ACTIONS.register("assist", () -> BasicActions.Assist.CODEC);
        ACTIONS.register("collect", () -> BasicActions.Collect.CODEC);
        ACTIONS.register("mine", () -> BasicActions.Mine.CODEC);
        ACTIONS.register("smelt", () -> BasicActions.Smelt.CODEC);
        ACTIONS.register("smelt_all", () -> BasicActions.SmeltAll.CODEC);
        ACTIONS.register("watch_smelt", () -> BasicActions.FurnaceTriggerAction.INSTALL_CODEC);
        ACTIONS.register("unwatch_smelt", () -> BasicActions.FurnaceTriggerAction.REMOVE_CODEC);
        ACTIONS.register("smelt_when_available", () -> BasicActions.FurnaceTriggerAction.RUN_CODEC);
        ACTIONS.register("fetch", () -> BasicActions.Fetch.CODEC);
        ACTIONS.register("follow", () -> BasicActions.Follow.CODEC);
        ACTIONS.register("wander", () -> BasicActions.Wander.CODEC);
        ACTIONS.register("cancel", () -> BasicActions.Cancel.CODEC);
        ACTIONS.register("block_interaction", () -> BlockInteractionAction.CODEC);
        ACTIONS.register("script", () -> ScriptActions.Action.CODEC);
        ACTIONS.register("script_task", () -> ScriptActions.Scheduled.CODEC);
        CONDITIONS.register("progress", () -> BasicConditions.Progress.CODEC);
        CONDITIONS.register("always", () -> BasicConditions.Always.CODEC);
        CONDITIONS.register("script", () -> ScriptActions.Condition.CODEC);
        ABILITY_TYPES.register("storage", () -> StorageAbility.CODEC);
        ABILITY_TYPES.register("strike", () -> StrikeAbility.CODEC);
        ABILITY_TYPES.register("block_interaction", () -> BlockInteractionAbility.CODEC);
        TRIGGER_TYPES.register(SpiritStorage.LOOT_CAPTURED.getPath(), () -> MapCodec.unit(new BuiltinTrigger(SpiritStorage.LOOT_CAPTURED)));
        ACTIONS.register(bus);
        CONDITIONS.register(bus);
        COMPONENTS.register(bus);
        ATTACHMENTS.register(bus);
        ENTITIES.register(bus);
        ABILITY_TYPES.register(bus);
        TRIGGER_TYPES.register(bus);
    }

    private static void registries(NewRegistryEvent event) {
        event.register(ACTION_TYPES);
        event.register(CONDITION_TYPES);
    }

    private static void dataPacks(DataPackRegistryEvent.NewRegistry event) {
        event.dataPackRegistry(PsychicResourceKeys.BEHAVIOR, SpiritBehavior.CODEC);
        event.dataPackRegistry(PsychicResourceKeys.GROWTH_PROFILE, SpiritGrowthProfile.CODEC);
        event.dataPackRegistry(PsychicResourceKeys.SPIRIT_MODULE, SpiritModule.CODEC);
        event.dataPackRegistry(PsychicResourceKeys.MODULE_BINDING, SpiritModuleBinding.CODEC);
        event.dataPackRegistry(PsychicResourceKeys.SPIRIT, SpiritDefinition.CODEC);
        event.dataPackRegistry(PsychicResourceKeys.MATERIAL_LANGUAGE, MaterialLanguage.CODEC);
    }
}
