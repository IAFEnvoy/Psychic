package com.iafenvoy.psychic.api;

import com.iafenvoy.psychic.data.SpiritGrowth;
import com.iafenvoy.psychic.data.SpiritNames;
import com.iafenvoy.psychic.data.SpiritState;
import com.iafenvoy.psychic.registry.PsychicRegistries;
import com.iafenvoy.psychic.spirit.SpiritProgression;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.Optional;

/**
 * A server-thread handle to the object that owns a spirit's persistent state.
 */
public sealed interface SpiritTarget {
    Optional<SpiritState> state();

    void state(SpiritState value);

    SpiritNames names();

    void names(SpiritNames value);

    Optional<SpiritGrowth> growth();

    void growth(SpiritGrowth value);

    record Carried(ItemStack stack) implements SpiritTarget {
        @Override
        public Optional<SpiritState> state() {
            return Optional.ofNullable(this.stack.get(PsychicRegistries.ITEM_SPIRIT.get()));
        }

        @Override
        public void state(SpiritState value) {
            this.stack.set(PsychicRegistries.ITEM_SPIRIT.get(), value);
        }

        @Override
        public Optional<SpiritGrowth> growth() {
            return Optional.ofNullable(this.stack.get(PsychicRegistries.ITEM_GROWTH));
        }

        @Override
        public void growth(SpiritGrowth value) {
            this.stack.set(PsychicRegistries.ITEM_GROWTH, value);
        }

        @Override
        public SpiritNames names() {
            return this.stack.getOrDefault(PsychicRegistries.ITEM_SPIRIT_NAMES, SpiritNames.EMPTY);
        }

        @Override
        public void names(SpiritNames value) {
            this.stack.set(PsychicRegistries.ITEM_SPIRIT_NAMES.get(), value);
        }

        public boolean heldBy(ServerPlayer player) {
            return this.stack == player.getMainHandItem() || this.stack == player.getOffhandItem();
        }
    }

    record Fixed(BlockEntity blockEntity) implements SpiritTarget {
        @Override
        public Optional<SpiritState> state() {
            return this.blockEntity.getExistingData(PsychicRegistries.BLOCK_SPIRIT);
        }

        @Override
        public void state(SpiritState value) {
            this.blockEntity.setData(PsychicRegistries.BLOCK_SPIRIT, value);
            this.blockEntity.setChanged();
            if (value.awakened()) SpiritProgression.track(this.blockEntity);
        }

        @Override
        public Optional<SpiritGrowth> growth() {
            return this.blockEntity.getExistingData(PsychicRegistries.BLOCK_GROWTH);
        }

        @Override
        public void growth(SpiritGrowth value) {
            this.blockEntity.setData(PsychicRegistries.BLOCK_GROWTH, value);
            this.blockEntity.setChanged();
        }

        @Override
        public SpiritNames names() {
            return this.blockEntity.getExistingData(PsychicRegistries.BLOCK_SPIRIT_NAMES).orElse(SpiritNames.EMPTY);
        }

        @Override
        public void names(SpiritNames value) {
            this.blockEntity.setData(PsychicRegistries.BLOCK_SPIRIT_NAMES, value);
            this.blockEntity.setChanged();
        }
    }
}
