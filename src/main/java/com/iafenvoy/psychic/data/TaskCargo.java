package com.iafenvoy.psychic.data;

import com.mojang.serialization.Codec;
import com.iafenvoy.psychic.Psychic;
import net.minecraft.resources.Identifier;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.neoforged.neoforge.transfer.item.ItemResource;

import java.util.List;

/**
 * Materials already withdrawn by a task and still awaiting delivery.
 */
public record TaskCargo(ItemResource resource, int amount, int experiencePerItem, Identifier behavior) {
    public static final Codec<TaskCargo> CODEC = RecordCodecBuilder.create(i -> i.group(
            ItemResource.CODEC.fieldOf("item").forGetter(TaskCargo::resource),
            Codec.intRange(1, 64).fieldOf("amount").forGetter(TaskCargo::amount),
            Codec.intRange(0, 10_000_000).optionalFieldOf("experience_per_item", 0).forGetter(TaskCargo::experiencePerItem),
            Identifier.CODEC.optionalFieldOf("behavior", Psychic.id("fetch")).forGetter(TaskCargo::behavior)
    ).apply(i, TaskCargo::new));
    public static final Codec<List<TaskCargo>> CONTENTS_CODEC = CODEC.listOf(1, 64);
}
