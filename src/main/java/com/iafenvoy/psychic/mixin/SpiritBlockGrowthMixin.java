package com.iafenvoy.psychic.mixin;

import com.iafenvoy.psychic.api.SpiritTarget;
import com.iafenvoy.psychic.runtime.SpiritProgression;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelChunk.class)
public abstract class SpiritBlockGrowthMixin {
    @Inject(method = "setBlockEntity", at = @At("TAIL"))
    private void psychic$trackGrowth(BlockEntity blockEntity, CallbackInfo callback) {
        if (new SpiritTarget.Fixed(blockEntity).identity().isPresent())
            SpiritProgression.track(blockEntity);
    }
}
