package com.iafenvoy.psychic.attachment;

import com.iafenvoy.psychic.data.storage.SpiritData;
import com.iafenvoy.psychic.registry.PsychicAttachments;
import com.iafenvoy.psychic.runtime.FurnaceWork.PendingLoad;
import com.iafenvoy.psychic.runtime.task.TaskScheduler;
import com.iafenvoy.saturn.data.storage.DataStorageHolder;
import com.mojang.serialization.MapCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jspecify.annotations.Nullable;

import java.util.Optional;

public final class BlockSpiritData {
    public static final MapCodec<BlockSpiritData> CODEC = SpiritData.STORAGE_CODEC.fieldOf("storage").xmap(BlockSpiritData::new, BlockSpiritData::storage);
    private final DataStorageHolder<Identifier> storage;
    private final TaskScheduler scheduler = new TaskScheduler();
    private @Nullable PendingLoad pendingLoad;
    private @Nullable Identifier bulkSmeltingTask;

    public BlockSpiritData(DataStorageHolder<Identifier> storage) {
        this.storage = storage;
    }

    public BlockSpiritData() {
        this(new DataStorageHolder<>());
    }

    public static BlockSpiritData of(BlockEntity block) {
        return block.getData(PsychicAttachments.BLOCK);
    }

    public static Optional<BlockSpiritData> existing(BlockEntity block) {
        return block.getExistingData(PsychicAttachments.BLOCK);
    }

    public DataStorageHolder<Identifier> storage() {
        return this.storage;
    }

    public TaskScheduler scheduler() {
        return this.scheduler;
    }

    public Optional<PendingLoad> pendingLoad() {
        return Optional.ofNullable(this.pendingLoad);
    }

    public void pendingLoad(@Nullable PendingLoad value) {
        this.pendingLoad = value;
    }

    public Optional<Identifier> bulkSmeltingTask() {
        return Optional.ofNullable(this.bulkSmeltingTask);
    }

    public void bulkSmeltingTask(@Nullable Identifier value) {
        this.bulkSmeltingTask = value;
    }

    public boolean hasSmeltingTask() {
        return this.pendingLoad != null || this.bulkSmeltingTask != null;
    }
}
