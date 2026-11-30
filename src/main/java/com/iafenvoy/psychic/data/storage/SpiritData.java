package com.iafenvoy.psychic.data.storage;

import com.iafenvoy.saturn.data.storage.DataStorage;
import com.iafenvoy.saturn.data.storage.DataStorageHolder;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.resources.Identifier;

import java.util.Objects;
import java.util.Optional;

/**
 * Value of the item component. Updates replace the holder so ItemStack copies never share mutable storage.
 */
public final class SpiritData {
    public static final Codec<DataStorageHolder<Identifier>> HOLDER_CODEC =
            Codec.lazyInitialized(() -> DataStorageHolder.codec(Identifier.CODEC));
    public static final Codec<SpiritData> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Identifier.CODEC.optionalFieldOf("block_entity_type").forGetter(SpiritData::blockType),
            HOLDER_CODEC.fieldOf("storage").forGetter(data -> data.storage)
    ).apply(instance, SpiritData::new));
    public static final SpiritData EMPTY = new SpiritData(Optional.empty(), new DataStorageHolder<>());
    private final Optional<Identifier> blockType;
    private final DataStorageHolder<Identifier> storage;

    private SpiritData(Optional<Identifier> blockType, DataStorageHolder<Identifier> storage) {
        this.blockType = blockType;
        this.storage = storage;
    }

    public static SpiritData forBlock(Identifier type, DataStorageHolder<Identifier> storage) {
        return new SpiritData(Optional.of(type), storage.copy());
    }

    public Optional<Identifier> blockType() {
        return this.blockType;
    }

    public DataStorageHolder<Identifier> snapshot() {
        return this.storage.copy();
    }

    public <D extends DataStorage> Optional<D> get(Identifier id, Class<D> kind) {
        return this.storage.get(id, kind).map(value -> kind.cast(value.copy()));
    }

    public SpiritData with(Identifier id, DataStorage value) {
        return new SpiritData(this.blockType, this.storage.with(id, value.copy()));
    }

    public SpiritData without(Identifier id) {
        DataStorageHolder<Identifier> next = this.storage.copy();
        return next.clear(id) ? new SpiritData(this.blockType, next) : this;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof SpiritData data && this.blockType.equals(data.blockType) && this.storage.equals(data.storage);
    }

    @Override
    public int hashCode() {
        return Objects.hash(this.blockType, this.storage);
    }
}
