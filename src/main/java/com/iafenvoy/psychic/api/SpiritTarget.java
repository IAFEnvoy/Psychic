package com.iafenvoy.psychic.api;

import com.iafenvoy.psychic.attachment.BlockSpiritData;
import com.iafenvoy.psychic.data.SpiritGrowth;
import com.iafenvoy.psychic.data.SpiritIdentity;
import com.iafenvoy.psychic.data.SpiritNames;
import com.iafenvoy.psychic.data.SpiritState;
import com.iafenvoy.psychic.data.storage.SpiritData;
import com.iafenvoy.psychic.data.storage.SpiritStorages;
import com.iafenvoy.psychic.registry.PsychicAttachments;
import com.iafenvoy.psychic.registry.PsychicDataComponents;
import com.iafenvoy.psychic.spirit.SpiritProgression;
import com.iafenvoy.saturn.data.storage.DataStorage;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.Optional;

/**
 * A handle to the storage of an item or a block spirit. Write changes through this handle.
 */
public sealed interface SpiritTarget {
    <D extends DataStorage> Optional<D> storage(Identifier id, Class<D> kind);

    void storage(Identifier id, DataStorage value);

    void clearStorage(Identifier id);

    default Optional<SpiritIdentity> identity() {
        return this.storage(SpiritStorages.IDENTITY, SpiritStorages.Identity.class).map(SpiritStorages.Identity::value);
    }

    default void identity(SpiritIdentity value) {
        this.storage(SpiritStorages.IDENTITY, new SpiritStorages.Identity(value));
    }

    default SpiritState state() {
        return this.storage(SpiritStorages.STATE, SpiritStorages.State.class).map(SpiritStorages.State::value)
                .orElse(SpiritState.DEFAULT);
    }

    default void state(SpiritState value) {
        this.storage(SpiritStorages.STATE, new SpiritStorages.State(value));
    }

    default SpiritNames names() {
        return this.identity().map(SpiritIdentity::names).orElse(SpiritNames.EMPTY);
    }

    default void names(SpiritNames value) {
        this.identity().ifPresent(identity -> this.identity(identity.withNames(value)));
    }

    default Optional<SpiritGrowth> growth() {
        return this.state().growth();
    }

    default void growth(SpiritGrowth value) {
        this.state(this.state().withGrowth(value));
    }

    record Carried(ItemStack stack) implements SpiritTarget {
        public SpiritData data() {
            return this.stack.getOrDefault(PsychicDataComponents.SPIRIT_DATA, SpiritData.EMPTY);
        }

        @Override
        public <D extends DataStorage> Optional<D> storage(Identifier id, Class<D> kind) {
            SpiritData data = this.data();
            return data.blockType().isEmpty() ? data.get(id, kind) : Optional.empty();
        }

        @Override
        public void storage(Identifier id, DataStorage value) {
            SpiritData data = this.data();
            if (data.blockType().isEmpty()) this.stack.set(PsychicDataComponents.SPIRIT_DATA, data.with(id, value));
        }

        @Override
        public void clearStorage(Identifier id) {
            SpiritData data = this.data();
            if (data.blockType().isPresent()) return;
            SpiritData updated = data.without(id);
            if (updated == data) return;
            if (updated.equals(SpiritData.EMPTY)) this.stack.remove(PsychicDataComponents.SPIRIT_DATA);
            else this.stack.set(PsychicDataComponents.SPIRIT_DATA, updated);
        }

        public boolean heldBy(ServerPlayer player) {
            return this.stack == player.getMainHandItem() || this.stack == player.getOffhandItem();
        }
    }

    record Fixed(BlockEntity blockEntity) implements SpiritTarget {
        @Override
        public Optional<SpiritIdentity> identity() {
            return this.blockEntity.getExistingData(PsychicAttachments.IDENTITY);
        }

        @Override
        public void identity(SpiritIdentity value) {
            this.blockEntity.setData(PsychicAttachments.IDENTITY, value);
            SpiritProgression.track(this.blockEntity);
        }

        @Override
        public <D extends DataStorage> Optional<D> storage(Identifier id, Class<D> kind) {
            return BlockSpiritData.existing(this.blockEntity).flatMap(data -> data.storage().get(id, kind))
                    .map(value -> kind.cast(value.copy()));
        }

        @Override
        public void storage(Identifier id, DataStorage value) {
            long tick = this.blockEntity.getLevel() == null ? 0 : this.blockEntity.getLevel().getGameTime();
            BlockSpiritData.of(this.blockEntity).storage().set(id, value.copy(), tick);
            this.blockEntity.setChanged();
        }

        @Override
        public void clearStorage(Identifier id) {
            if (BlockSpiritData.existing(this.blockEntity).filter(data -> data.storage().clear(id)).isPresent())
                this.blockEntity.setChanged();
        }
    }
}
