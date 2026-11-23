package com.iafenvoy.psychic.mixin;

import com.iafenvoy.psychic.spirit.BlockSpiritTransfer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

@Mixin(BlockBehaviour.BlockStateBase.class)
abstract class BlockDropsMixin {
    @Inject(method = "getDrops", at = @At("RETURN"), cancellable = true)
    private void psychic$saveSpirit(LootParams.Builder params, CallbackInfoReturnable<List<ItemStack>> info) {
        info.setReturnValue(BlockSpiritTransfer.drops((BlockState) (Object) this,
                params.getOptionalParameter(LootContextParams.BLOCK_ENTITY), info.getReturnValue()));
    }
}
