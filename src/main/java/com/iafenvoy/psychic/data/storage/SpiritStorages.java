package com.iafenvoy.psychic.data.storage;

import com.iafenvoy.psychic.Psychic;
import com.iafenvoy.psychic.data.*;
import com.iafenvoy.psychic.runtime.SpiritStorage;
import com.iafenvoy.saturn.data.storage.DataStorage;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;

import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Registered persistent storage values shared by spirit items and block entities.
 */
public final class SpiritStorages {
    public static final Identifier STATE = Psychic.id("state");
    public static final Identifier IDENTITY = Psychic.id("identity");
    public static final Identifier CARGO = Psychic.id("task_cargo");
    public static final Identifier INVENTORY = Psychic.id("inventory");
    public static final Identifier FURNACE_ORDER = Psychic.id("furnace_order");
    public static final Identifier FURNACE_TRIGGER = Psychic.id("furnace_trigger");

    public static final Identifier ACHIEVEMENTS = Psychic.id("achievements");

    public record AchievementProgress(int count, boolean completed) {
        private static final Codec<AchievementProgress> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.intRange(0, Integer.MAX_VALUE).fieldOf("count").forGetter(AchievementProgress::count),
                Codec.BOOL.fieldOf("completed").forGetter(AchievementProgress::completed)
        ).apply(i, AchievementProgress::new));
    }

    public static final class Achievements extends Value<Map<Identifier, AchievementProgress>> {
        public static final MapCodec<Achievements> CODEC = Codec.unboundedMap(Identifier.CODEC, AchievementProgress.CODEC)
                .fieldOf("progress").xmap(Achievements::new, Achievements::value);

        public Achievements(Map<Identifier, AchievementProgress> value) {
            super(Map.copyOf(value));
        }

        @Override
        public MapCodec<Achievements> codec() {
            return CODEC;
        }

        @Override
        public Achievements copy() {
            return new Achievements(this.value());
        }
    }

    private SpiritStorages() {
    }

    public abstract static class Value<T> extends DataStorage {
        private final T value;

        protected Value(T value) {
            this.value = Objects.requireNonNull(value);
        }

        public T value() {
            return this.value;
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof Value<?> storage && this.getClass() == storage.getClass()
                    && this.value.equals(storage.value);
        }

        @Override
        public int hashCode() {
            return this.value.hashCode();
        }
    }

    public static final class State extends Value<SpiritState> {
        public static final MapCodec<State> CODEC = SpiritState.CODEC
                .xmap(State::new, State::value);

        public State(SpiritState value) {
            super(value);
        }

        @Override
        public MapCodec<State> codec() {
            return CODEC;
        }

        @Override
        public State copy() {
            return new State(this.value());
        }
    }

    public static final class Identity extends Value<SpiritIdentity> {
        public static final MapCodec<Identity> CODEC = SpiritIdentity.CODEC
                .xmap(Identity::new, Identity::value);

        public Identity(SpiritIdentity value) {
            super(value);
        }

        @Override
        public MapCodec<Identity> codec() {
            return CODEC;
        }

        @Override
        public Identity copy() {
            return new Identity(this.value());
        }
    }

    public static final class Cargo extends Value<List<TaskCargo>> {
        public static final MapCodec<Cargo> CODEC = TaskCargo.CONTENTS_CODEC.fieldOf("cargo")
                .xmap(Cargo::new, Cargo::value);

        public Cargo(List<TaskCargo> value) {
            super(List.copyOf(value));
        }

        @Override
        public MapCodec<Cargo> codec() {
            return CODEC;
        }

        @Override
        public Cargo copy() {
            return new Cargo(this.value());
        }
    }

    public static final class Inventory extends Value<ItemContainerContents> {
        public static final MapCodec<Inventory> CODEC = SpiritStorage.CODEC.fieldOf("inventory")
                .xmap(Inventory::new, Inventory::value);

        public Inventory(ItemContainerContents value) {
            super(value);
        }

        @Override
        public MapCodec<Inventory> codec() {
            return CODEC;
        }

        @Override
        public Inventory copy() {
            return new Inventory(this.value());
        }
    }

    public static final class Order extends Value<FurnaceOrder> {
        public static final MapCodec<Order> CODEC = FurnaceOrder.CODEC.fieldOf("order")
                .xmap(Order::new, Order::value);

        public Order(FurnaceOrder value) {
            super(value);
        }

        @Override
        public MapCodec<Order> codec() {
            return CODEC;
        }

        @Override
        public Order copy() {
            FurnaceOrder value = this.value();
            return new Order(new FurnaceOrder(value.requester(), value.ingredient().copy(), value.result().copy(),
                    value.remaining(), value.produced(), value.outputCount(), value.experiencePerItem()));
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof Order order)) return false;
            FurnaceOrder first = this.value();
            FurnaceOrder second = order.value();
            return first.requester().equals(second.requester()) && first.remaining() == second.remaining()
                    && first.produced() == second.produced() && first.outputCount() == second.outputCount()
                    && first.experiencePerItem() == second.experiencePerItem()
                    && ItemStack.matches(first.ingredient(), second.ingredient()) && ItemStack.matches(first.result(), second.result());
        }

        @Override
        public int hashCode() {
            FurnaceOrder value = this.value();
            return Objects.hash(value.requester(), value.remaining(), value.produced(), value.outputCount(), value.experiencePerItem(),
                    ItemStack.hashItemAndComponents(value.ingredient()), ItemStack.hashItemAndComponents(value.result()));
        }
    }

    public static final class Trigger extends Value<FurnaceTrigger> {
        public static final MapCodec<Trigger> CODEC = FurnaceTrigger.CODEC
                .xmap(Trigger::new, Trigger::value);

        public Trigger(FurnaceTrigger value) {
            super(value);
        }

        @Override
        public MapCodec<Trigger> codec() {
            return CODEC;
        }

        @Override
        public Trigger copy() {
            return new Trigger(this.value());
        }
    }

}
