package com.iafenvoy.psychic.mixin;

import com.iafenvoy.psychic.menu.CarrierTransferMenu;
import com.mojang.serialization.Codec;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

@Mixin(ServerPlayer.class)
public abstract class CarrierMenuSaveMixin {
    @Unique
    private static final String psychic$INPUTS = "psychic:carrier_menu_inputs";
    @Unique
    private static final Codec<List<ItemStack>> psychic$INPUTS_CODEC = ItemStack.CODEC.listOf(0, 4);
    @Unique
    private List<ItemStack> psychic$unreturned = List.of();

    @Inject(method = "addAdditionalSaveData", at = @At("RETURN"))
    private void psychic$saveInputs(ValueOutput output, CallbackInfo callback) {
        ServerPlayer player = (ServerPlayer) (Object) this;
        List<ItemStack> inputs = player.containerMenu instanceof CarrierTransferMenu transfer
                ? transfer.copyUnreturnedInputs() : this.psychic$unreturned;
        if (!inputs.isEmpty()) output.store(psychic$INPUTS, psychic$INPUTS_CODEC, inputs);
    }

    @Inject(method = "readAdditionalSaveData", at = @At("RETURN"))
    private void psychic$loadInputs(ValueInput input, CallbackInfo callback) {
        this.psychic$unreturned = input.read(psychic$INPUTS, psychic$INPUTS_CODEC).orElse(List.of());
    }

    @Inject(method = "tick", at = @At("RETURN"))
    private void psychic$returnInputs(CallbackInfo callback) {
        if (this.psychic$unreturned.isEmpty()) return;
        ServerPlayer player = (ServerPlayer) (Object) this;
        if (!player.isAlive()) return;
        List<ItemStack> inputs = this.psychic$unreturned;
        this.psychic$unreturned = List.of();
        inputs.forEach(player.getInventory()::placeItemBackInInventory);
    }
}
