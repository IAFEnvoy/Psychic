package com.iafenvoy.psychic.network.payload;

import com.iafenvoy.psychic.Psychic;
import com.iafenvoy.psychic.runtime.CarrierTransfer;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import org.jspecify.annotations.NonNull;

import java.util.List;

public record CarrierTransferPreview(int container, int revision, boolean ready, Component message,
                                     List<Component> roles) implements CustomPacketPayload {
    public static final Type<CarrierTransferPreview> TYPE = new Type<>(Psychic.id("carrier_transfer_preview"));
    public static final StreamCodec<RegistryFriendlyByteBuf, CarrierTransferPreview> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.CONTAINER_ID, CarrierTransferPreview::container,
            ByteBufCodecs.VAR_INT, CarrierTransferPreview::revision,
            ByteBufCodecs.BOOL, CarrierTransferPreview::ready,
            ComponentSerialization.STREAM_CODEC, CarrierTransferPreview::message,
            ComponentSerialization.STREAM_CODEC.apply(ByteBufCodecs.list(CarrierTransfer.MAX_ROLES)), CarrierTransferPreview::roles,
            CarrierTransferPreview::new);

    @Override
    public @NonNull Type<CarrierTransferPreview> type() {
        return TYPE;
    }
}
