package com.iafenvoy.psychic.data;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

public record SpiritVisual(ItemStack stack, Identifier render) {
    public static final StreamCodec<RegistryFriendlyByteBuf, SpiritVisual> STREAM_CODEC = StreamCodec.composite(
            ItemStack.STREAM_CODEC, SpiritVisual::stack,
            Identifier.STREAM_CODEC, SpiritVisual::render,
            SpiritVisual::new);

    public boolean sameVisual(SpiritVisual other) {
        return this.render.equals(other.render) && ItemStack.matches(this.stack, other.stack);
    }
}
