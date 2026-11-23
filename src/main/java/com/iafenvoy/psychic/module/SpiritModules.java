package com.iafenvoy.psychic.module;

import com.iafenvoy.assistant.routing.DirectiveContract;
import com.iafenvoy.psychic.Psychic;
import com.iafenvoy.psychic.api.SpiritTarget;
import com.iafenvoy.psychic.api.TaskMana;
import com.iafenvoy.psychic.api.TaskPolicy;
import com.iafenvoy.psychic.data.SpiritBehavior;
import com.iafenvoy.psychic.data.SpiritModule;
import com.iafenvoy.psychic.data.SpiritModuleBinding;
import com.iafenvoy.psychic.registry.PsychicRegistries;
import com.iafenvoy.psychic.registry.PsychicResourceKeys;
import com.iafenvoy.saturn.data.ability.Ability;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntityType;

import java.util.*;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public final class SpiritModules {
    private SpiritModules() {
    }

    public static List<Holder<SpiritModule>> forTarget(ServerLevel level, SpiritTarget target) {
        return switch (target) {
            case SpiritTarget.Carried carried ->
                    forEntityType(level, PsychicRegistries.SPIRIT_ENTITY.get(), carried.stack());
            case SpiritTarget.Fixed fixed -> forBlockEntityType(level, fixed.blockEntity().getType());
        };
    }

    public static List<Holder<SpiritModule>> forEntityType(ServerLevel level, EntityType<?> type, ItemStack stack) {
        Holder<EntityType<?>> holder = BuiltInRegistries.ENTITY_TYPE.wrapAsHolder(type);
        return bound(level, binding -> binding.matchesEntity(holder, stack));
    }

    public static List<Holder<SpiritModule>> forBlockEntityType(ServerLevel level, BlockEntityType<?> type) {
        Holder<BlockEntityType<?>> holder = BuiltInRegistries.BLOCK_ENTITY_TYPE.wrapAsHolder(type);
        return bound(level, binding -> binding.matchesBlockEntity(holder));
    }

    public static TaskMana taskMana(ServerLevel level, SpiritTarget target, Identifier task) {
        return forTarget(level, target).stream().map(module -> module.value().taskMana().get(task))
                .filter(Objects::nonNull).findFirst().orElse(TaskMana.FREE);
    }

    public static List<Holder<Ability>> abilities(ServerLevel level, SpiritTarget target) {
        return forTarget(level, target).stream().flatMap(module -> module.value().abilities().stream()).distinct().toList();
    }

    private static List<Holder<SpiritModule>> bound(ServerLevel level, Predicate<SpiritModuleBinding> matches) {
        Registry<SpiritModule> modules = level.registryAccess().lookupOrThrow(PsychicResourceKeys.SPIRIT_MODULE);
        return level.registryAccess().lookupOrThrow(PsychicResourceKeys.MODULE_BINDING).listElements()
                .filter(entry -> matches.test(entry.value())).sorted(Comparator.comparing(entry -> entry.key().identifier()))
                .flatMap(entry -> expand(modules, entry.value())).distinct().toList();
    }

    private static Stream<Holder<SpiritModule>> expand(Registry<SpiritModule> modules, SpiritModuleBinding binding) {
        return binding.modules().stream().flatMap(reference -> reference.map(Stream::of,
                tag -> modules.get(tag).stream().flatMap(HolderSet.Named::stream)));
    }

    public static Map<Identifier, List<String>> triggerConcepts(ServerLevel level, SpiritTarget target,
                                                                List<Holder.Reference<SpiritBehavior>> tasks) {
        Map<Identifier, Identifier> operations = new HashMap<>();
        for (Holder.Reference<SpiritBehavior> task : tasks)
            task.value().routing().map(DirectiveContract::operation)
                    .ifPresent(operation -> operations.put(task.key().identifier(), operation));
        if (operations.isEmpty()) return Map.of();

        Map<Identifier, Set<String>> concepts = new LinkedHashMap<>();
        forTarget(level, target).stream().map(Holder::value).forEach(module -> module.tasks().stream().map(operations::get)
                .filter(Objects::nonNull).distinct().forEach(operation ->
                        concepts.computeIfAbsent(operation, unused -> new LinkedHashSet<>())
                                .addAll(module.triggerWords().getOrDefault(operation, List.of()))));
        return concepts.entrySet().stream().filter(entry -> !entry.getValue().isEmpty())
                .collect(Collectors.toUnmodifiableMap(Map.Entry::getKey, entry -> List.copyOf(entry.getValue())));
    }

    public static void validate(ServerLevel level, Registry<SpiritBehavior> tasks) {
        Registry<SpiritModule> modules = level.registryAccess().lookupOrThrow(PsychicResourceKeys.SPIRIT_MODULE);
        modules.listElements().forEach(module -> {
            Set<Identifier> operations = new HashSet<>();
            for (Identifier id : module.value().tasks()) {
                Optional<Holder.Reference<SpiritBehavior>> task = tasks.get(id);
                if (task.isEmpty())
                    Psychic.LOGGER.warn("Spirit module {} references missing task {}", module.key().identifier(), id);
                else task.get().value().routing().map(DirectiveContract::operation).ifPresent(operations::add);
            }
            for (Identifier operation : module.value().triggerWords().keySet())
                if (!operations.contains(operation))
                    Psychic.LOGGER.warn("Spirit module {} has trigger words for operation {} without a matching task",
                            module.key().identifier(), operation);
        });
        level.registryAccess().lookupOrThrow(PsychicResourceKeys.MODULE_BINDING).listElements().forEach(entry -> {
            SpiritModuleBinding binding = entry.value();
            TaskPolicy.Target target = binding.entityType().isPresent() ? TaskPolicy.Target.CARRIED : TaskPolicy.Target.FIXED;
            expand(modules, binding).flatMap(module -> module.value().tasks().stream()).distinct().forEach(id -> {
                if (tasks.get(id).filter(task -> !task.value().supports(target)).isPresent())
                    Psychic.LOGGER.warn("Spirit module binding {} has an incompatible task {}", entry.key().identifier(), id);
            });
        });
    }
}
