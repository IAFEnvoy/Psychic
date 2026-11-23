package com.iafenvoy.psychic.data;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.UUIDUtil;
import net.minecraft.resources.Identifier;

import java.util.UUID;

public record FurnaceTrigger(UUID requester, Identifier container, Identifier ingredient) {
    public static final MapCodec<FurnaceTrigger> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            UUIDUtil.CODEC.fieldOf("requester").forGetter(FurnaceTrigger::requester),
            Identifier.CODEC.fieldOf("container").forGetter(FurnaceTrigger::container),
            Identifier.CODEC.fieldOf("ingredient").forGetter(FurnaceTrigger::ingredient)
    ).apply(instance, FurnaceTrigger::new));

    public String arguments() {
        return this.container + " " + this.ingredient;
    }
}
