package com.iafenvoy.psychic.network.payload;

import com.iafenvoy.psychic.Psychic;
import com.iafenvoy.saturn.data.IconReference;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.NonNull;

import java.util.List;
import java.util.Optional;

public record SpiritWheelS2CPayload(List<Entry> entries) implements CustomPacketPayload {
    public static final int MAX_ENTRIES = 256;
    public static final SpiritWheelS2CPayload EMPTY = new SpiritWheelS2CPayload(List.of());
    public static final Type<SpiritWheelS2CPayload> TYPE = new Type<>(Psychic.id("spirit_wheel"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SpiritWheelS2CPayload> STREAM_CODEC =
            Entry.STREAM_CODEC.apply(ByteBufCodecs.list(MAX_ENTRIES))
                    .map(SpiritWheelS2CPayload::new, SpiritWheelS2CPayload::entries);

    @Override
    public @NonNull Type<SpiritWheelS2CPayload> type() {
        return TYPE;
    }

    public record Entry(Identifier id, Component title, Optional<IconReference> icon, Optional<Component> unavailable,
                        long cooldownEnd, int cooldownLength) {
        private static final StreamCodec<RegistryFriendlyByteBuf, Entry> STREAM_CODEC = StreamCodec.composite(
                Identifier.STREAM_CODEC, Entry::id,
                ComponentSerialization.STREAM_CODEC, Entry::title,
                ByteBufCodecs.optional(ByteBufCodecs.fromCodecWithRegistries(IconReference.CODEC)), Entry::icon,
                ByteBufCodecs.optional(ComponentSerialization.STREAM_CODEC), Entry::unavailable,
                ByteBufCodecs.VAR_LONG, Entry::cooldownEnd,
                ByteBufCodecs.VAR_INT, Entry::cooldownLength,
                Entry::new);
    }
}
