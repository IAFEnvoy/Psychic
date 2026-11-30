package com.iafenvoy.psychic.spirit;

import com.iafenvoy.psychic.api.SpiritTarget;
import com.iafenvoy.psychic.attachment.BlockSpiritData;
import com.iafenvoy.psychic.data.SpiritIdentity;
import com.iafenvoy.psychic.data.storage.SpiritData;
import com.iafenvoy.psychic.data.storage.SpiritStorages;
import com.iafenvoy.psychic.registry.PsychicAttachments;
import com.iafenvoy.psychic.registry.PsychicDataComponents;
import com.iafenvoy.saturn.data.storage.DataStorageHolder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public final class BlockSpiritTransfer {
    private static final Set<Identifier> BLOCK_LOCAL = ConcurrentHashMap.newKeySet();

    private BlockSpiritTransfer() {
    }

    /**
     * State at these addresses is saved in the world but discarded when a block becomes an item.
     */
    public static void retainInBlock(Identifier id) {
        BLOCK_LOCAL.add(id);
    }

    public static List<ItemStack> drops(BlockState state, @Nullable BlockEntity block, List<ItemStack> drops) {
        if (block == null || drops.isEmpty()) return drops;
        SpiritTarget.Fixed target = new SpiritTarget.Fixed(block);
        SpiritIdentity identity = target.identity().orElse(null);
        if (identity == null || target.growth().isEmpty()) return drops;
        for (int index = 0; index < drops.size(); index++) {
            ItemStack drop = drops.get(index);
            if (!drop.is(state.getBlock().asItem())) continue;
            DataStorageHolder<Identifier> storage = BlockSpiritData.of(block).storage().with(SpiritStorages.IDENTITY, new SpiritStorages.Identity(identity));
            BLOCK_LOCAL.forEach(storage::clear);
            SpiritData data = SpiritData.forBlock(BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(block.getType()), storage);
            ItemStack single = drop.copyWithCount(1);
            single.set(DataComponents.MAX_STACK_SIZE, 1);
            single.set(PsychicDataComponents.SPIRIT_DATA, data);
            ArrayList<ItemStack> result = new ArrayList<>(drops);
            result.set(index, single);
            if (drop.getCount() > 1) result.add(index + 1, drop.copyWithCount(drop.getCount() - 1));
            return result;
        }
        return drops;
    }

    public static void restore(BlockEntity block, ItemStack stack) {
        if (!(block.getLevel() instanceof ServerLevel)) return;
        SpiritData data = stack.get(PsychicDataComponents.SPIRIT_DATA);
        if (data == null || data.blockType().filter(BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(block.getType())::equals).isEmpty())
            return;
        SpiritIdentity identity = data.get(SpiritStorages.IDENTITY, SpiritStorages.Identity.class)
                .map(SpiritStorages.Identity::value).orElse(null);
        if (identity == null) return;
        DataStorageHolder<Identifier> storage = data.snapshot();
        storage.clear(SpiritStorages.IDENTITY);
        BLOCK_LOCAL.forEach(storage::clear);
        block.setData(PsychicAttachments.BLOCK, new BlockSpiritData(storage));
        new SpiritTarget.Fixed(block).identity(identity);
    }
}
