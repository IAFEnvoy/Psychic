package com.iafenvoy.psychic.network.payload;

import com.iafenvoy.psychic.Psychic;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.NonNull;

import java.util.List;

public record StructureReferencesS2CPayload(List<Identifier> structures,
                                            List<Identifier> structureTags) implements CustomPacketPayload {
    public static final Type<StructureReferencesS2CPayload> TYPE = new Type<>(Psychic.id("structure_references"));
    public static final StreamCodec<RegistryFriendlyByteBuf, StructureReferencesS2CPayload> STREAM_CODEC = StreamCodec.composite(
            Identifier.STREAM_CODEC.apply(ByteBufCodecs.list()), StructureReferencesS2CPayload::structures,
            Identifier.STREAM_CODEC.apply(ByteBufCodecs.list()), StructureReferencesS2CPayload::structureTags,
            StructureReferencesS2CPayload::new);

    @Override
    public @NonNull Type<StructureReferencesS2CPayload> type() {
        return TYPE;
    }
}
