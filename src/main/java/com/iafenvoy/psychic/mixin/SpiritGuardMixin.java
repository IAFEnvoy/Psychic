package com.iafenvoy.psychic.mixin;

import com.iafenvoy.psychic.runtime.SpiritGuard;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Stack;

@Mixin(LivingEntity.class)
public abstract class SpiritGuardMixin {
    @Shadow
    protected Stack<DamageContainer> damageContainers;

    @Unique
    private LivingEntity psychic$self() {
        return (LivingEntity) (Object) this;
    }

    @Inject(method = "checkTotemDeathProtection", at = @At("RETURN"), cancellable = true)
    private void psychic$guard(DamageSource killingDamage, CallbackInfoReturnable<Boolean> result) {
        if (!result.getReturnValueZ() && this.psychic$self() instanceof ServerPlayer player
                && this.damageContainers != null && !this.damageContainers.isEmpty()
                && SpiritGuard.protect(player, killingDamage, this.damageContainers.peek().getNewDamage())) {
            result.setReturnValue(true);
        }
    }
}
