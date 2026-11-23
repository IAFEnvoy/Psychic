package com.iafenvoy.psychic.spirit;

import com.iafenvoy.psychic.api.SpiritTarget;
import com.iafenvoy.psychic.data.BlockSpiritData;
import com.iafenvoy.psychic.data.SpiritGrowth;
import com.iafenvoy.psychic.data.SpiritNames;
import com.iafenvoy.psychic.data.SpiritState;
import com.iafenvoy.psychic.registry.PsychicRegistries;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

public final class BlockSpiritTransfer {
    private BlockSpiritTransfer() {
    }

    public static List<ItemStack> drops(BlockState state, @Nullable BlockEntity block, List<ItemStack> drops) {
        if (block == null || drops.isEmpty()) return drops;
        SpiritTarget.Fixed target = new SpiritTarget.Fixed(block);
        SpiritState spirit = target.state().filter(SpiritState::awakened).orElse(null);
        SpiritGrowth growth = target.growth().orElse(null);
        if (spirit == null || growth == null) return drops;
        for (int index = 0; index < drops.size(); index++) {
            ItemStack drop = drops.get(index);
            if (!drop.is(state.getBlock().asItem())) continue;
            SpiritNames names = target.names();
            BlockSpiritData data = new BlockSpiritData(BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(block.getType()),
                    spirit.ordered(null), names, block.getExistingData(PsychicRegistries.FURNACE_TRIGGER), growth);
            ItemStack single = drop.copyWithCount(1);
            single.set(DataComponents.MAX_STACK_SIZE, 1);
            single.set(PsychicRegistries.BLOCK_SPIRIT_ITEM, data);
            ArrayList<ItemStack> result = new ArrayList<>(drops);
            result.set(index, single);
            if (drop.getCount() > 1) result.add(index + 1, drop.copyWithCount(drop.getCount() - 1));
            return result;
        }
        return drops;
    }

    public static void restore(BlockEntity block, ItemStack stack) {
        if (!(block.getLevel() instanceof ServerLevel)) return;
        BlockSpiritData data = stack.get(PsychicRegistries.BLOCK_SPIRIT_ITEM);
        if (data == null || !data.type().equals(BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(block.getType()))) return;
        SpiritTarget.Fixed target = new SpiritTarget.Fixed(block);
        target.growth(data.growth());
        target.state(data.state().ordered(null));
        target.names(data.names());
        if (block instanceof FurnaceBlockEntity)
            data.furnaceTrigger().ifPresent(trigger -> block.setData(PsychicRegistries.FURNACE_TRIGGER, trigger));
    }
}
