package com.iafenvoy.psychic.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.UUIDUtil;
import net.minecraft.world.item.ItemStack;

import java.util.UUID;

public record FurnaceOrder(UUID requester, ItemStack ingredient, ItemStack result, int remaining,
                           int produced, int outputCount, int experiencePerItem) {
    public static final Codec<FurnaceOrder> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            UUIDUtil.CODEC.fieldOf("requester").forGetter(FurnaceOrder::requester),
            ItemStack.CODEC.fieldOf("ingredient").forGetter(FurnaceOrder::ingredient),
            ItemStack.CODEC.fieldOf("result").forGetter(FurnaceOrder::result),
            Codec.intRange(1, 64).fieldOf("remaining").forGetter(FurnaceOrder::remaining),
            Codec.intRange(0, 99).fieldOf("produced").forGetter(FurnaceOrder::produced),
            Codec.intRange(0, 99).fieldOf("output_count").forGetter(FurnaceOrder::outputCount),
            Codec.intRange(0, 10_000_000).optionalFieldOf("experience_per_item", 0).forGetter(FurnaceOrder::experiencePerItem)
    ).apply(instance, FurnaceOrder::new));

    public FurnaceOrder cooked(int currentOutput) {
        return new FurnaceOrder(this.requester, this.ingredient, this.result, this.remaining - 1,
                this.produced + this.result.getCount(), currentOutput, this.experiencePerItem);
    }

}
