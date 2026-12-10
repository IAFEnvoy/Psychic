package com.iafenvoy.psychic.mixin;

import com.iafenvoy.psychic.data.storage.SpiritData;
import com.iafenvoy.psychic.registry.PsychicDataComponents;
import com.iafenvoy.psychic.runtime.BlockSpiritTransfer;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.storage.ValueInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(BlockEntity.class)
public abstract class BlockEntityPlacementMixin {
    @Unique
    private BlockEntity psychic$self() {
        return (BlockEntity) (Object) this;
    }

    @Inject(method = "applyComponentsFromItemStack", at = @At("TAIL"))
    private void psychic$restoreSpirit(ItemStack stack, CallbackInfo info) {
        BlockEntity block = this.psychic$self();
        BlockSpiritTransfer.restore(block, stack);
        psychic$discardCarrierSnapshot(block);
    }

    @Inject(method = "loadWithComponents", at = @At("TAIL"))
    private void psychic$discardLegacyCarrierSnapshot(ValueInput input, CallbackInfo info) {
        psychic$discardCarrierSnapshot(this.psychic$self());
    }

    @Unique
    private static void psychic$discardCarrierSnapshot(BlockEntity block) {
        // The attachment owns live spirit state. The item component is only used to transport it.
        DataComponentMap components = block.components();
        DataComponentType<SpiritData> spiritData = PsychicDataComponents.SPIRIT_DATA.get();
        if (components.has(spiritData)) block.setComponents(components.filter(type -> type != spiritData));
    }
}
