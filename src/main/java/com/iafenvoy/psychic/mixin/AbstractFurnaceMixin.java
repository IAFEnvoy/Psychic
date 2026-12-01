package com.iafenvoy.psychic.mixin;

import com.iafenvoy.psychic.runtime.FurnaceAutomation;
import com.iafenvoy.psychic.runtime.FurnaceWork;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AbstractFurnaceBlockEntity.class)
public abstract class AbstractFurnaceMixin {
    @Inject(method = "serverTick", at = @At("HEAD"))
    private static void psychic$checkOrder(ServerLevel level, BlockPos pos, BlockState state, AbstractFurnaceBlockEntity entity, CallbackInfo info) {
        FurnaceWork.beforeTick(level, entity);
    }

    @Inject(method = "serverTick", at = @At("RETURN"))
    private static void psychic$checkTriggers(ServerLevel level, BlockPos pos, BlockState state, AbstractFurnaceBlockEntity entity, CallbackInfo info) {
        if (entity instanceof FurnaceBlockEntity standard) FurnaceAutomation.tick(level, standard);
    }

    @Inject(method = "serverTick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/entity/AbstractFurnaceBlockEntity;setRecipeUsed(Lnet/minecraft/world/item/crafting/RecipeHolder;)V", shift = At.Shift.AFTER))
    private static void psychic$recordSmelt(ServerLevel level, BlockPos pos, BlockState state, AbstractFurnaceBlockEntity entity, CallbackInfo info) {
        FurnaceWork.cooked(level, entity);
    }
}
