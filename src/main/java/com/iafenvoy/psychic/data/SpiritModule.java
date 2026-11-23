package com.iafenvoy.psychic.data;

import com.iafenvoy.psychic.api.TaskMana;
import com.iafenvoy.saturn.data.ability.Ability;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;

import java.util.HashSet;
import java.util.List;
import java.util.Map;

/**
 * A reusable group of tasks, Saturn abilities and Assistant Core lexicon references.
 */
public record SpiritModule(List<Identifier> tasks, Map<Identifier, List<String>> triggerWords,
                           Map<Identifier, TaskMana> taskMana, List<Holder<Ability>> abilities) {
    public static final Codec<SpiritModule> CODEC = RecordCodecBuilder.<SpiritModule>create(instance -> instance.group(
                    Identifier.CODEC.listOf(0, 256).optionalFieldOf("tasks", List.of()).forGetter(SpiritModule::tasks),
                    Codec.unboundedMap(Identifier.CODEC, Codec.string(1, 64).listOf(1, 32)).optionalFieldOf("trigger_words", Map.of()).forGetter(SpiritModule::triggerWords),
                    Codec.unboundedMap(Identifier.CODEC, TaskMana.CODEC).optionalFieldOf("task_mana", Map.of()).forGetter(SpiritModule::taskMana),
                    Ability.CODEC.listOf(0, 256).optionalFieldOf("abilities", List.of()).forGetter(SpiritModule::abilities)
            ).apply(instance, SpiritModule::new)
    ).validate(module -> {
        if (module.tasks.isEmpty() && module.abilities.isEmpty())
            return DataResult.error(() -> "A spirit module needs at least one task or ability");
        if (!new HashSet<>(module.tasks).containsAll(module.taskMana.keySet()))
            return DataResult.error(() -> "task_mana keys must be listed in tasks");
        return DataResult.success(module);
    });

    public SpiritModule {
        tasks = List.copyOf(tasks);
        triggerWords = Map.copyOf(triggerWords);
        taskMana = Map.copyOf(taskMana);
        abilities = abilities.stream().distinct().toList();
    }
}
