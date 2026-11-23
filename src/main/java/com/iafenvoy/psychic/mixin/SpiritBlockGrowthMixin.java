package com.iafenvoy.psychic.mixin;

import com.iafenvoy.psychic.data.SpiritState;
import com.iafenvoy.psychic.registry.PsychicRegistries;
import com.iafenvoy.psychic.spirit.SpiritProgression;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelChunk.class)
public abstract class SpiritBlockGrowthMixin {
    @Inject(method = "setBlockEntity", at = @At("TAIL"))
    private void psychic$trackGrowth(BlockEntity block, CallbackInfo callback) {
        if (block.getExistingData(PsychicRegistries.BLOCK_SPIRIT).filter(SpiritState::awakened).isPresent())
            SpiritProgression.track(block);
    }
}
