package com.iafenvoy.psychic.mixin;

import com.iafenvoy.psychic.runtime.BlockSpiritTransfer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

@Mixin(BlockBehaviour.BlockStateBase.class)
public abstract class BlockDropsMixin {
    @Unique
    private BlockBehaviour.BlockStateBase psychic$self() {
        return (BlockBehaviour.BlockStateBase) (Object) this;
    }

    @Inject(method = "getDrops", at = @At("RETURN"), cancellable = true)
    private void psychic$saveSpirit(LootParams.Builder params, CallbackInfoReturnable<List<ItemStack>> info) {
        if (this.psychic$self() instanceof BlockState state)
            info.setReturnValue(BlockSpiritTransfer.drops(state, params.getOptionalParameter(LootContextParams.BLOCK_ENTITY), info.getReturnValue()));
    }
}
