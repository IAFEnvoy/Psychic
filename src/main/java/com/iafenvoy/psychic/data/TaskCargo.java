package com.iafenvoy.psychic.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.neoforged.neoforge.transfer.item.ItemResource;

import java.util.List;

/**
 * Materials already withdrawn by a task and still awaiting delivery.
 */
public record TaskCargo(ItemResource resource, int amount, int experiencePerItem) {
    public static final Codec<TaskCargo> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            ItemResource.CODEC.fieldOf("item").forGetter(TaskCargo::resource),
            Codec.intRange(1, 64).fieldOf("amount").forGetter(TaskCargo::amount),
            Codec.intRange(0, 10_000_000).optionalFieldOf("experience_per_item", 0).forGetter(TaskCargo::experiencePerItem)
    ).apply(instance, TaskCargo::new));
    public static final Codec<List<TaskCargo>> CONTENTS_CODEC = Codec.withAlternative(CODEC.listOf(1, 64), CODEC, List::of);

}
