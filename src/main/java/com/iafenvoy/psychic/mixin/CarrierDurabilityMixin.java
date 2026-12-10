package com.iafenvoy.psychic.mixin;

import com.iafenvoy.psychic.runtime.CarrierRecovery;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.function.Consumer;

@Mixin(ItemStack.class)
public abstract class CarrierDurabilityMixin {
    @WrapOperation(method = "applyDamage(ILnet/minecraft/world/entity/LivingEntity;Ljava/util/function/Consumer;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/ItemStack;shrink(I)V"))
    private void psychic$fracture(ItemStack stack, int amount, Operation<Void> original, int newDamage, LivingEntity player, Consumer<Item> onBreak) {
        if (player instanceof ServerPlayer serverPlayer) {
            CarrierRecovery.Fracture fracture = CarrierRecovery.capture(serverPlayer, stack);
            original.call(stack, amount);
            if (fracture != null) CarrierRecovery.fractured(serverPlayer, stack, fracture);
        } else original.call(stack, amount);
    }
}
