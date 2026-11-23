package com.iafenvoy.psychic.data;

import com.iafenvoy.psychic.entity.SpiritEntity;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Saves the entity's stack alongside the player's inventory in a single save.
 */
public final class SpiritFlight {
    private static final Codec<SpiritFlight> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            ItemStack.CODEC.fieldOf("item").forGetter(SpiritFlight::stack),
            Codec.INT.fieldOf("slot").forGetter(SpiritFlight::slot)
    ).apply(instance, SpiritFlight::new));
    public static final MapCodec<List<SpiritFlight>> FLIGHTS_CODEC = CODEC.listOf()
            .<List<SpiritFlight>>xmap(ArrayList::new, flights -> flights.stream().filter(flight -> !flight.stack().isEmpty()).toList())
            .fieldOf("flights");

    private final int slot;
    private ItemStack storedStack;
    private @Nullable SpiritEntity entity;

    public SpiritFlight(ItemStack stack, int slot) {
        this.storedStack = stack;
        this.slot = slot;
    }

    public int slot() {
        return this.slot;
    }

    public ItemStack stack() {
        return this.entity == null ? this.storedStack : this.entity.stack();
    }

    public @Nullable SpiritEntity entity() {
        return this.entity;
    }

    public void bind(SpiritEntity entity) {
        entity.setStack(this.storedStack);
        this.entity = entity;
        this.storedStack = ItemStack.EMPTY;
    }

    public void suspend() {
        if (this.entity != null) {
            this.entity.cancelTasks();
            this.storedStack = this.entity.stack();
            this.entity.setStack(ItemStack.EMPTY);
            this.entity.discard();
            this.entity = null;
        }
    }

    public ItemStack take() {
        this.suspend();
        ItemStack stack = this.storedStack;
        this.storedStack = ItemStack.EMPTY;
        return stack;
    }
}
