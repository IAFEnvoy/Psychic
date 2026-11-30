package com.iafenvoy.psychic.mixin;

import com.iafenvoy.psychic.spirit.BlockSpiritTransfer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(BlockEntity.class)
public abstract class BlockEntityPlacementMixin {
    @Inject(method = "applyComponentsFromItemStack", at = @At("TAIL"))
    private void psychic$restoreSpirit(ItemStack stack, CallbackInfo info) {
        BlockSpiritTransfer.restore((BlockEntity) (Object) this, stack);
    }
}
