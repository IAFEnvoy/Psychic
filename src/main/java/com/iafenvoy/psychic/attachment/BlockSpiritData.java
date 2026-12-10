package com.iafenvoy.psychic.attachment;

import com.iafenvoy.psychic.data.storage.SpiritData;
import com.iafenvoy.psychic.registry.PsychicAttachments;
import com.iafenvoy.psychic.runtime.FurnaceWork.PendingLoad;
import com.iafenvoy.psychic.runtime.task.TaskScheduler;
import com.iafenvoy.saturn.data.storage.DataStorageHolder;
import com.mojang.serialization.MapCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jspecify.annotations.Nullable;

import java.util.Optional;

public final class BlockSpiritData {
    public static final MapCodec<BlockSpiritData> CODEC = SpiritData.STORAGE_CODEC.fieldOf("storage").xmap(BlockSpiritData::new, BlockSpiritData::storage);
    private final DataStorageHolder<Identifier> storage;
    private final TaskScheduler scheduler = new TaskScheduler();
    private long cookCount;
    private ItemStack cookInput = ItemStack.EMPTY;
    private ItemStack cookedInput = ItemStack.EMPTY;
    private ItemStack cookedOutput = ItemStack.EMPTY;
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

    public long cookCount() {
        return this.cookCount;
    }

    public ItemStack cookedInput() {
        return this.cookedInput;
    }

    public ItemStack cookedOutput() {
        return this.cookedOutput;
    }

    public void beginCookTick(ItemStack input) {
        if (!ItemStack.isSameItemSameComponents(this.cookInput, input))
            this.cookInput = input.copyWithCount(1);
    }

    public void recordCook(ItemStack output) {
        this.cookCount++;
        this.cookedInput = this.cookInput;
        this.cookedOutput = output.copyWithCount(1);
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
