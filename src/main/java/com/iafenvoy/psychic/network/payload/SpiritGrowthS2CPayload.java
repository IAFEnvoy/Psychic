package com.iafenvoy.psychic.network.payload;

import com.iafenvoy.psychic.Psychic;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import org.jspecify.annotations.NonNull;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public record SpiritGrowthS2CPayload(Optional<UUID> selected, List<Entry> entries) implements CustomPacketPayload {
    public static final Type<SpiritGrowthS2CPayload> TYPE = new Type<>(Psychic.id("spirit_growth"));
    public static final int MAX_ENTRIES = 64;
    public static final SpiritGrowthS2CPayload EMPTY = new SpiritGrowthS2CPayload(Optional.empty(), List.of());
    public static final StreamCodec<RegistryFriendlyByteBuf, SpiritGrowthS2CPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.optional(UUIDUtil.STREAM_CODEC), SpiritGrowthS2CPayload::selected,
            Entry.STREAM_CODEC.apply(ByteBufCodecs.list(MAX_ENTRIES)), SpiritGrowthS2CPayload::entries,
            SpiritGrowthS2CPayload::new);

    @Override
    public @NonNull Type<SpiritGrowthS2CPayload> type() {
        return TYPE;
    }

    public record Entry(UUID id, Component name, int rank, int mana, int capacity, long experience, long next) {
        private static final StreamCodec<RegistryFriendlyByteBuf, Entry> STREAM_CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, Entry::id,
                ComponentSerialization.STREAM_CODEC, Entry::name,
                ByteBufCodecs.VAR_INT, Entry::rank,
                ByteBufCodecs.VAR_INT, Entry::mana,
                ByteBufCodecs.VAR_INT, Entry::capacity,
                ByteBufCodecs.VAR_LONG, Entry::experience,
                ByteBufCodecs.VAR_LONG, Entry::next,
                Entry::new);
    }
}
